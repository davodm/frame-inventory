#!/usr/bin/env python3
"""Profile the legacy frame inventory CSV using only the standard library."""

from __future__ import annotations

import argparse
import csv
import json
import re
from collections import Counter
from decimal import Decimal, InvalidOperation
from pathlib import Path


DEFAULT_CSV = Path(__file__).resolve().parents[1] / "data" / "inventory_frame.csv"
POINT_RE = re.compile(
    r"^POINT\s*\(\s*"
    r"([+-]?(?:\d+(?:\.\d*)?|\.\d+))\s+"
    r"([+-]?(?:\d+(?:\.\d*)?|\.\d+))"
    r"\s*\)$",
    re.IGNORECASE,
)
POSTCODE_RE = re.compile(r"^([A-Z]+)([0-9][A-Z0-9]?)([0-9])([A-Z]{2})$")
EXAMPLE_LIMIT = 5


def normalized_postcode(value: str) -> str:
    return "".join(value.upper().split())


def derive_postcode_parts(postcode: str) -> tuple[str, str, str, str] | None:
    match = POSTCODE_RE.fullmatch(normalized_postcode(postcode))
    if not match:
        return None
    return match.groups()


def parse_point(value: str) -> tuple[Decimal, Decimal] | None:
    match = POINT_RE.fullmatch(value.strip())
    if not match:
        return None
    try:
        return Decimal(match.group(1)), Decimal(match.group(2))
    except InvalidOperation:
        return None


def add_example(examples: list[str], value: str) -> None:
    if len(examples) < EXAMPLE_LIMIT:
        examples.append(value)


def top_values(counter: Counter[str]) -> str:
    values = sorted(counter.items(), key=lambda item: (-item[1], item[0]))[:5]
    return "; ".join(
        f"{json.dumps(value, ensure_ascii=False)} ({count})"
        for value, count in values
    ) or "-"


def duplicate_values(counter: Counter[str]) -> list[tuple[str, int]]:
    return sorted(
        ((value, count) for value, count in counter.items() if count > 1),
        key=lambda item: (-item[1], item[0]),
    )


def print_uniqueness(label: str, counter: Counter[str], blank_count: int) -> None:
    duplicates = duplicate_values(counter)
    unique = blank_count == 0 and not duplicates
    repeated_rows = sum(count - 1 for _, count in duplicates)
    print(
        f"{label} unique: {'yes' if unique else 'no'} "
        f"({blank_count} blank; {len(duplicates)} duplicated values; "
        f"{repeated_rows} rows beyond first occurrences)"
    )
    if duplicates:
        examples = "; ".join(
            f"{json.dumps(value)} ({count})" for value, count in duplicates[:5]
        )
        print(f"  Duplicate examples: {examples}")


def profile(csv_path: Path) -> None:
    with csv_path.open("r", encoding="utf-8-sig", newline="") as csv_file:
        reader = csv.reader(csv_file)
        try:
            columns = next(reader)
        except StopIteration as exc:
            raise ValueError(f"CSV is empty: {csv_path}") from exc

        if len(columns) != len(set(columns)):
            raise ValueError("CSV contains duplicate column names")

        blanks = Counter({column: 0 for column in columns})
        values = {column: Counter() for column in columns}
        row_count = 0

        identity_values = {
            column: Counter()
            for column in ("frame_id", "site_no", "broadsign_display_unit_id")
        }
        largest_frame_id: tuple[int, str] | None = None
        non_numeric_frame_ids: list[str] = []

        point_results: Counter[str] = Counter()
        point_examples: list[str] = []
        postcode_results: Counter[str] = Counter()
        postcode_component_mismatches: Counter[str] = Counter()
        postcode_examples: list[str] = []
        location_id_mismatches = 0
        location_id_examples: list[str] = []

        for line_number, raw_row in enumerate(reader, start=2):
            if len(raw_row) != len(columns):
                raise ValueError(
                    f"Line {line_number} has {len(raw_row)} fields; "
                    f"expected {len(columns)}"
                )

            row_count += 1
            row = {column: value.strip() for column, value in zip(columns, raw_row)}

            for column, value in row.items():
                if value:
                    values[column][value] += 1
                else:
                    blanks[column] += 1

            for column, counter in identity_values.items():
                if row[column]:
                    counter[row[column]] += 1

            frame_id = row["frame_id"]
            if frame_id:
                try:
                    numeric_frame_id = int(frame_id)
                except ValueError:
                    add_example(non_numeric_frame_ids, frame_id)
                else:
                    if largest_frame_id is None or numeric_frame_id > largest_frame_id[0]:
                        largest_frame_id = numeric_frame_id, frame_id

            point = parse_point(row["location"])
            try:
                latitude = Decimal(row["latitude"])
                longitude = Decimal(row["longitude"])
            except InvalidOperation:
                latitude = longitude = None

            if point is None or latitude is None or longitude is None:
                point_results["missing_or_unparseable"] += 1
                add_example(
                    point_examples,
                    f"frame_id={frame_id!r}, location={row['location']!r}, "
                    f"latitude={row['latitude']!r}, longitude={row['longitude']!r}",
                )
            else:
                first, second = point
                matches_lat_lon = first == latitude and second == longitude
                matches_lon_lat = first == longitude and second == latitude
                if matches_lat_lon and matches_lon_lat:
                    point_results["both"] += 1
                elif matches_lat_lon:
                    point_results["latitude_longitude"] += 1
                elif matches_lon_lat:
                    point_results["longitude_latitude"] += 1
                else:
                    point_results["mismatch"] += 1
                    add_example(
                        point_examples,
                        f"frame_id={frame_id!r}, location={row['location']!r}, "
                        f"latitude={row['latitude']!r}, longitude={row['longitude']!r}",
                    )

            postcode = row["postcode"]
            if not postcode:
                postcode_results["blank"] += 1
            else:
                derived_parts = derive_postcode_parts(postcode)
                if derived_parts is None:
                    postcode_results["unparseable"] += 1
                    add_example(
                        postcode_examples,
                        f"frame_id={frame_id!r}, postcode={postcode!r}",
                    )
                else:
                    component_names = (
                        "postcode_area",
                        "postcode_district",
                        "postcode_sector",
                        "postcode_unit",
                    )
                    expected = dict(zip(component_names, derived_parts))
                    mismatched = [
                        name
                        for name in component_names
                        if row[name].upper() != expected[name]
                    ]
                    if mismatched:
                        postcode_results["component_mismatch"] += 1
                        postcode_component_mismatches.update(mismatched)
                        actual = {name: row[name] for name in component_names}
                        add_example(
                            postcode_examples,
                            f"frame_id={frame_id!r}, postcode={postcode!r}, "
                            f"expected={expected!r}, actual={actual!r}",
                        )
                    else:
                        postcode_results["match"] += 1

            expected_location_id = normalized_postcode(postcode).lower()
            if row["location_id"] != expected_location_id:
                location_id_mismatches += 1
                add_example(
                    location_id_examples,
                    f"frame_id={frame_id!r}, postcode={postcode!r}, "
                    f"expected={expected_location_id!r}, actual={row['location_id']!r}",
                )

    print(f"File: {csv_path}")
    print(f"Rows: {row_count}")
    print("\nColumn profile (distinct and top values exclude blanks)")
    print("column | blanks | distinct | top 5 values")
    print("--- | ---: | ---: | ---")
    for column in columns:
        print(
            f"{column} | {blanks[column]} | {len(values[column])} | "
            f"{top_values(values[column])}"
        )

    print("\nIntegrity checks")
    print_uniqueness("frame_id", identity_values["frame_id"], blanks["frame_id"])
    if largest_frame_id is None:
        print("Largest numeric frame_id: none")
    else:
        print(f"Largest numeric frame_id: {largest_frame_id[1]}")
    if non_numeric_frame_ids:
        print(f"  Non-numeric frame_id examples: {', '.join(non_numeric_frame_ids)}")

    point_total = sum(point_results.values())
    print(
        "Location POINT comparison: "
        f"latitude/longitude={point_results['latitude_longitude']}; "
        f"longitude/latitude={point_results['longitude_latitude']}; "
        f"both={point_results['both']}; mismatched={point_results['mismatch']}; "
        f"missing or unparseable={point_results['missing_or_unparseable']}; "
        f"total={point_total}"
    )
    if point_examples:
        print("  Mismatch/missing examples:")
        for example in point_examples:
            print(f"  - {example}")

    postcode_can_always_be_derived = (
        postcode_results["match"] == row_count
        and not postcode_results["blank"]
        and not postcode_results["unparseable"]
        and not postcode_results["component_mismatch"]
    )
    print(
        "Postcode components always derivable and matching: "
        f"{'yes' if postcode_can_always_be_derived else 'no'} "
        f"(match={postcode_results['match']}; "
        f"component mismatch={postcode_results['component_mismatch']}; "
        f"unparseable={postcode_results['unparseable']}; "
        f"blank={postcode_results['blank']})"
    )
    if postcode_component_mismatches:
        details = ", ".join(
            f"{name}={count}"
            for name, count in sorted(postcode_component_mismatches.items())
        )
        print(f"  Mismatches by component: {details}")
    if postcode_examples:
        print("  Postcode examples:")
        for example in postcode_examples:
            print(f"  - {example}")

    print(
        "location_id equals lower-cased postcode without spaces: "
        f"{'yes' if location_id_mismatches == 0 else 'no'} "
        f"({location_id_mismatches} mismatches)"
    )
    if location_id_examples:
        print("  Mismatch examples:")
        for example in location_id_examples:
            print(f"  - {example}")

    print_uniqueness("site_no", identity_values["site_no"], blanks["site_no"])
    print_uniqueness(
        "broadsign_display_unit_id",
        identity_values["broadsign_display_unit_id"],
        blanks["broadsign_display_unit_id"],
    )

    completely_empty = [column for column in columns if blanks[column] == row_count]
    print(
        "Completely empty columns: "
        + (", ".join(completely_empty) if completely_empty else "none")
    )


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "csv_path",
        nargs="?",
        type=Path,
        default=DEFAULT_CSV,
        help=f"CSV to profile (default: {DEFAULT_CSV})",
    )
    args = parser.parse_args()
    profile(args.csv_path)


if __name__ == "__main__":
    main()
