package com.global.ct.frameinventory.importing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class CsvFrameHeader {

    private static final Set<String> REQUIRED_HEADERS = Set.of(
            "frame_id", "type_classic_digital", "format", "environment", "created_date", "modified_date",
            "postcode", "site_no", "inventory_site_no", "address", "region", "country_code", "town",
            "illumination_type_id", "number_of_slots", "status", "status_reason", "longitude", "latitude",
            "distance_to_closest_school", "panel_number", "station", "size_code", "impact_weight",
            "production_rate_card", "airport", "price_entity_id", "broadsign_display_unit_id",
            "broadsign_frame_id", "broadsign_domain_id", "linked_frame_ids", "aspect_ratio_code",
            "pixel_height", "pixel_width", "t_size", "premium", "pricing_grade");
    private static final Set<String> IGNORED_HEADERS = Set.of(
            "location", "postcode_area", "postcode_district", "postcode_sector", "postcode_unit",
            "size_group_code", "location_id", "production_rate_card_legacy");
    private static final Set<String> ALLOWED_HEADERS = allowedHeaders();

    private CsvFrameHeader() {
    }

    static void validateHeaders(List<String> headers) {
        List<CsvHeaderValidationException.HeaderIssue> issues = new ArrayList<>();
        Map<String, Integer> counts = new HashMap<>();
        for (String header : headers) {
            if (header.isBlank()) {
                issues.add(new CsvHeaderValidationException.HeaderIssue(
                        "header", "BLANK_HEADER", "Header names must not be blank"));
                continue;
            }
            counts.merge(header, 1, Integer::sum);
            if (!ALLOWED_HEADERS.contains(header)) {
                issues.add(new CsvHeaderValidationException.HeaderIssue(
                        header, "UNKNOWN_HEADER", "Header is not supported"));
            }
        }
        counts.entrySet().stream()
                .filter(entry -> entry.getValue() > 1)
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> issues.add(new CsvHeaderValidationException.HeaderIssue(
                        entry.getKey(), "DUPLICATE_HEADER", "Header must occur exactly once")));
        REQUIRED_HEADERS.stream()
                .filter(header -> !counts.containsKey(header))
                .sorted()
                .forEach(header -> issues.add(new CsvHeaderValidationException.HeaderIssue(
                        header, "MISSING_HEADER", "Required header is missing")));
        if (!issues.isEmpty()) {
            throw new CsvHeaderValidationException(issues);
        }
    }

    static Map<String, Integer> headerIndexes(List<String> headers) {
        Map<String, Integer> indexes = new LinkedHashMap<>();
        for (int index = 0; index < headers.size(); index++) {
            indexes.put(headers.get(index), index);
        }
        return indexes;
    }

    private static Set<String> allowedHeaders() {
        Set<String> headers = new HashSet<>(REQUIRED_HEADERS);
        headers.addAll(IGNORED_HEADERS);
        return Set.copyOf(headers);
    }
}
