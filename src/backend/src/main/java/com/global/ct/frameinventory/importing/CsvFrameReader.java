package com.global.ct.frameinventory.importing;

import com.global.ct.frameinventory.frame.FrameWriteInput;
import com.global.ct.frameinventory.importing.CsvFrameRowMapper.RowDraft;
import jakarta.validation.Validator;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PushbackInputStream;
import java.io.UncheckedIOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.commons.csv.CSVException;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

public final class CsvFrameReader {

    static final long APPLICATION_ID_START = 3_000_000_000L;
    private static final int MAX_DATA_RECORDS = 10_000;

    private static final CSVFormat CSV_FORMAT = CSVFormat.RFC4180.builder()
            .setIgnoreEmptyLines(false)
            .get();

    private final CsvFrameRowMapper rowMapper;
    private final ExistingFrameLookup existingFrameLookup;

    public CsvFrameReader(Validator validator, ExistingFrameLookup existingFrameLookup) {
        this.rowMapper = new CsvFrameRowMapper(Objects.requireNonNull(validator, "validator"));
        this.existingFrameLookup = Objects.requireNonNull(existingFrameLookup, "existingFrameLookup");
    }

    public Result read(InputStream source, Set<String> formatCodes) throws IOException {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(formatCodes, "formatCodes");
        try (InputStream withoutBom = withoutUtf8Bom(source);
                InputStreamReader reader = utf8Reader(withoutBom);
                CSVParser parser = CSV_FORMAT.parse(reader)) {
            var records = parser.iterator();
            List<String> headers = readHeaders(records);
            Map<String, Integer> headerIndexes = CsvFrameHeader.headerIndexes(headers);
            List<RowDraft> drafts = new ArrayList<>();
            while (records.hasNext()) {
                CSVRecord record = records.next();
                checkRowLimit(record);
                drafts.add(rowMapper.mapRow(record, headers.size(), headerIndexes));
            }
            applyDuplicateIdRule(drafts);
            applyFormatRule(drafts, formatCodes);
            Map<Long, Set<Long>> existingLinks = findExistingLinks(drafts);
            applyReservedRangeRule(drafts, existingLinks.keySet());
            CsvFrameLinkGroups.applyLinkRules(drafts, existingLinks);

            List<RowResult> rows = drafts.stream().map(RowDraft::result).toList();
            List<ValidRow> validRows = rows.stream()
                    .filter(ValidRow.class::isInstance)
                    .map(ValidRow.class::cast)
                    .toList();
            List<LinkGroup> linkGroups = CsvFrameLinkGroups.linkGroups(validRows);
            return new Result(rows, linkGroups);
        }
    }

    public void validateUpload(InputStream source) throws IOException {
        Objects.requireNonNull(source, "source");
        try (InputStream withoutBom = withoutUtf8Bom(source);
                InputStreamReader reader = utf8Reader(withoutBom);
                CSVParser parser = CSV_FORMAT.parse(reader)) {
            var records = parser.iterator();
            readHeaders(records);
            try {
                records.forEachRemaining(CsvFrameReader::checkRowLimit);
            } catch (UncheckedIOException exception) {
                // The worker reports unreadable CSV data through the Import Job.
                if (!(exception.getCause() instanceof CSVException
                        || exception.getCause() instanceof CharacterCodingException)) {
                    throw exception.getCause();
                }
            }
        }
    }

    private static List<String> readHeaders(Iterator<CSVRecord> records) {
        if (!records.hasNext()) {
            throw new CsvHeaderValidationException(List.of(
                    new CsvHeaderValidationException.HeaderIssue(
                            "header", "HEADER_REQUIRED", "CSV header is required")));
        }
        List<String> headers = records.next().toList();
        CsvFrameHeader.validateHeaders(headers);
        return headers;
    }

    private static void checkRowLimit(CSVRecord record) {
        if (record.getRecordNumber() - 1 > MAX_DATA_RECORDS) {
            throw new ImportTooManyRowsException();
        }
    }

    private Map<Long, Set<Long>> findExistingLinks(List<RowDraft> drafts) {
        Set<Long> candidateIds = drafts.stream()
                .map(draft -> draft.frameId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));
        drafts.stream()
                .map(draft -> draft.validValue)
                .filter(Objects::nonNull)
                .flatMap(row -> row.linkedFrameIds().stream())
                .forEach(candidateIds::add);
        if (candidateIds.isEmpty()) {
            return Map.of();
        }
        return existingFrameLookup.findExistingLinks(Set.copyOf(candidateIds));
    }

    private static void applyFormatRule(List<RowDraft> drafts, Set<String> formatCodes) {
        drafts.stream()
                .filter(draft -> draft.validValue != null)
                .filter(draft -> draft.validValue.input().format().formatCode() != null)
                .filter(draft -> !formatCodes.contains(draft.validValue.input().format().formatCode()))
                .forEach(draft -> draft.issue(
                        "format", "UNKNOWN_FORMAT", "must identify an existing format definition"));
    }

    private static void applyReservedRangeRule(List<RowDraft> drafts, Set<Long> existing) {
        drafts.stream()
                .filter(draft -> draft.frameId != null)
                .filter(draft -> draft.frameId >= APPLICATION_ID_START)
                .filter(draft -> !existing.contains(draft.frameId))
                .forEach(draft -> draft.issue(
                        "frame_id", "RESERVED_FRAME_ID", "new frame IDs must be below 3000000000"));
    }

    private static void applyDuplicateIdRule(List<RowDraft> drafts) {
        Map<Long, Long> counts = drafts.stream()
                .map(draft -> draft.frameId)
                .filter(Objects::nonNull)
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        drafts.stream()
                .filter(draft -> draft.frameId != null)
                .filter(draft -> counts.get(draft.frameId) > 1)
                .forEach(draft -> draft.issue(
                        "frame_id", "DUPLICATE_FRAME_ID", "frame ID occurs more than once in the file"));
    }

    private static InputStream withoutUtf8Bom(InputStream source) throws IOException {
        PushbackInputStream stream = new PushbackInputStream(source, 3);
        byte[] prefix = stream.readNBytes(3);
        boolean bom = prefix.length == 3
                && prefix[0] == (byte) 0xEF
                && prefix[1] == (byte) 0xBB
                && prefix[2] == (byte) 0xBF;
        if (!bom && prefix.length > 0) {
            stream.unread(prefix);
        }
        return stream;
    }

    private static InputStreamReader utf8Reader(InputStream source) {
        return new InputStreamReader(source, StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT));
    }

    public interface ExistingFrameLookup {
        Map<Long, Set<Long>> findExistingLinks(Set<Long> candidateIds);
    }

    public record Result(List<RowResult> rows, List<LinkGroup> linkGroups) {
        public Result {
            rows = List.copyOf(rows);
            linkGroups = List.copyOf(linkGroups);
        }
    }

    public sealed interface RowResult permits ValidRow, InvalidRow {
        long line();

        Long frameId();
    }

    public record ValidRow(
            long line,
            Long frameId,
            Instant createdAt,
            Instant modifiedAt,
            FrameWriteInput input,
            Set<Long> linkedFrameIds) implements RowResult {
        public ValidRow {
            linkedFrameIds = Set.copyOf(linkedFrameIds);
        }
    }

    public record InvalidRow(long line, Long frameId, List<RowIssue> issues) implements RowResult {
        public InvalidRow {
            issues = List.copyOf(issues);
        }
    }

    public record RowIssue(long line, Long frameId, String field, String code, String message) {
    }

    public record LinkGroup(Set<Long> frameIds) {
        public LinkGroup {
            frameIds = Set.copyOf(frameIds);
        }
    }
}
