package com.global.ct.frameinventory.importing;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;

final class FullInventoryCsvFixture {

    private static final CSVFormat INPUT_FORMAT = CSVFormat.RFC4180.builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .get();

    private final byte[] canonicalCsv;
    private final List<String> headers;
    private final List<List<String>> rows;

    private FullInventoryCsvFixture(
            byte[] canonicalCsv, List<String> headers, List<List<String>> rows) {
        this.canonicalCsv = canonicalCsv.clone();
        this.headers = List.copyOf(headers);
        this.rows = rows.stream().map(List::copyOf).toList();
    }

    static FullInventoryCsvFixture load() throws IOException {
        byte[] canonical;
        try (var source = FullInventoryCsvFixture.class
                .getResourceAsStream("/importing/inventory_frame.csv")) {
            if (source == null) {
                throw new IllegalStateException("Missing canonical inventory_frame.csv test resource");
            }
            canonical = source.readAllBytes();
        }
        try (var reader = new InputStreamReader(
                        new ByteArrayInputStream(canonical), StandardCharsets.UTF_8);
                CSVParser parser = INPUT_FORMAT.parse(reader)) {
            return new FullInventoryCsvFixture(
                    canonical,
                    parser.getHeaderNames(),
                    parser.stream().map(record -> record.toList()).toList());
        }
    }

    byte[] canonicalCsv() {
        return canonicalCsv.clone();
    }

    List<Long> frameIds() {
        int frameIdColumn = columnIndex("frame_id");
        return rows.stream().map(row -> Long.valueOf(row.get(frameIdColumn))).toList();
    }

    byte[] withValue(String frameId, String column, String newValue) throws IOException {
        int frameIdColumn = columnIndex("frame_id");
        int changedColumn = columnIndex(column);
        int matches = 0;
        List<List<String>> changedRows = new ArrayList<>(rows.size());
        for (List<String> row : rows) {
            List<String> changed = new ArrayList<>(row);
            if (row.get(frameIdColumn).equals(frameId)) {
                changed.set(changedColumn, newValue);
                matches++;
            }
            changedRows.add(changed);
        }
        if (matches != 1) {
            throw new IllegalArgumentException("Expected exactly one fixture row for frame " + frameId);
        }
        return write(changedRows);
    }

    byte[] withDuplicatedFirstRow() throws IOException {
        List<List<String>> duplicated = new ArrayList<>(rows);
        duplicated.add(rows.getFirst());
        return write(duplicated);
    }

    private int columnIndex(String column) {
        int index = headers.indexOf(column);
        if (index < 0) {
            throw new IllegalArgumentException("Unknown fixture column " + column);
        }
        return index;
    }

    private byte[] write(List<List<String>> outputRows) throws IOException {
        try (var bytes = new ByteArrayOutputStream();
                var writer = new OutputStreamWriter(bytes, StandardCharsets.UTF_8);
                CSVPrinter printer = new CSVPrinter(writer, CSVFormat.RFC4180)) {
            printer.printRecord(headers);
            for (List<String> row : outputRows) {
                printer.printRecord(row);
            }
            printer.flush();
            return bytes.toByteArray();
        }
    }
}
