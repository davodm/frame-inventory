package com.global.ct.frameinventory.importing;

import com.global.ct.frameinventory.frame.DisplayType;
import com.global.ct.frameinventory.frame.ExternalReferenceType;
import com.global.ct.frameinventory.frame.ExternalSystem;
import com.global.ct.frameinventory.frame.FrameEnvironment;
import com.global.ct.frameinventory.frame.FrameStatus;
import com.global.ct.frameinventory.frame.FrameWriteInput;
import com.global.ct.frameinventory.frame.FrameWriteRules;
import com.global.ct.frameinventory.frame.FrameWriteInput.Commercial;
import com.global.ct.frameinventory.frame.FrameWriteInput.Coordinates;
import com.global.ct.frameinventory.frame.FrameWriteInput.ExternalReference;
import com.global.ct.frameinventory.frame.FrameWriteInput.Format;
import com.global.ct.frameinventory.frame.FrameWriteInput.Location;
import com.global.ct.frameinventory.frame.PricingGrade;
import com.global.ct.frameinventory.frame.SizeClass;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PushbackInputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

public final class CsvFrameReader {

    static final long APPLICATION_ID_START = 3_000_000_000L;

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
    private static final CSVFormat CSV_FORMAT = CSVFormat.RFC4180.builder()
            .setIgnoreEmptyLines(false)
            .get();
    private static final DateTimeFormatter SOURCE_TIME = DateTimeFormatter
            .ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final ZoneId SOURCE_ZONE = ZoneId.of("Europe/London");

    private final Validator validator;
    private final ExistingFrameLookup existingFrameLookup;
    private final KnownFormatLookup knownFormatLookup;

    public CsvFrameReader(Validator validator, ExistingFrameLookup existingFrameLookup) {
        this(validator, existingFrameLookup, formatCodes -> formatCodes);
    }

    public CsvFrameReader(
            Validator validator,
            ExistingFrameLookup existingFrameLookup,
            KnownFormatLookup knownFormatLookup) {
        this.validator = Objects.requireNonNull(validator, "validator");
        this.existingFrameLookup = Objects.requireNonNull(existingFrameLookup, "existingFrameLookup");
        this.knownFormatLookup = Objects.requireNonNull(knownFormatLookup, "knownFormatLookup");
    }

    public Result read(InputStream source) throws IOException {
        Objects.requireNonNull(source, "source");
        try (InputStream withoutBom = withoutUtf8Bom(source);
                InputStreamReader reader = utf8Reader(withoutBom);
                CSVParser parser = CSV_FORMAT.parse(reader)) {
            List<CSVRecord> records = parser.getRecords();
            if (records.isEmpty()) {
                throw new CsvHeaderValidationException(List.of(
                        new CsvHeaderValidationException.HeaderIssue(
                                "header", "HEADER_REQUIRED", "CSV header is required")));
            }

            List<String> headers = records.getFirst().toList();
            validateHeaders(headers);
            Map<String, Integer> headerIndexes = headerIndexes(headers);
            List<RowDraft> drafts = records.stream().skip(1)
                    .map(record -> mapRow(record, headers.size(), headerIndexes))
                    .toList();
            applyDuplicateIdRule(drafts);
            applyFormatRule(drafts);
            Set<Long> existingFrameIds = findExistingFrameIds(drafts);
            applyReservedRangeRule(drafts, existingFrameIds);
            applyLinkRules(drafts, existingFrameIds);

            List<RowResult> rows = drafts.stream().map(RowDraft::result).toList();
            List<ValidRow> validRows = rows.stream()
                    .filter(ValidRow.class::isInstance)
                    .map(ValidRow.class::cast)
                    .toList();
            List<LinkGroup> linkGroups = linkGroups(validRows);
            return new Result(rows, linkGroups);
        }
    }

    public void validateHeader(InputStream source) throws IOException {
        Objects.requireNonNull(source, "source");
        try (InputStream withoutBom = withoutUtf8Bom(source);
                InputStreamReader reader = utf8Reader(withoutBom);
                CSVParser parser = CSV_FORMAT.parse(reader)) {
            var records = parser.iterator();
            if (!records.hasNext()) {
                throw new CsvHeaderValidationException(List.of(
                        new CsvHeaderValidationException.HeaderIssue(
                                "header", "HEADER_REQUIRED", "CSV header is required")));
            }
            validateHeaders(records.next().toList());
        }
    }

    private RowDraft mapRow(CSVRecord record, int expectedColumns, Map<String, Integer> indexes) {
        long line = record.getRecordNumber();
        RowDraft draft = new RowDraft(line);
        if (record.size() != expectedColumns) {
            draft.issue(null, "INVALID_COLUMN_COUNT", "Row has a different number of columns than the header");
            return draft;
        }

        Function<String, String> value = header -> record.get(indexes.get(header));
        Long frameId = draft.requiredLong("frame_id", value.apply("frame_id"));
        draft.frameId = frameId;
        if (frameId != null && frameId <= 0) {
            draft.issue("frame_id", "OUT_OF_RANGE", "must be a positive 64-bit integer");
        }

        Instant createdAt = draft.requiredTime("created_date", value.apply("created_date"));
        Instant modifiedAt = draft.requiredTime("modified_date", value.apply("modified_date"));
        Coordinates coordinates = draft.coordinates(value.apply("latitude"), value.apply("longitude"));

        Location location = new Location(
                nullable(value.apply("site_no")),
                draft.optionalInteger("inventory_site_no", value.apply("inventory_site_no")),
                preferred(nullable(value.apply("station")), nullable(value.apply("airport"))),
                nullable(value.apply("address")),
                nullable(value.apply("region")),
                nullable(value.apply("country_code")),
                nullable(value.apply("town")),
                nullable(value.apply("postcode")),
                coordinates,
                draft.optionalEnum("environment", value.apply("environment"), FrameEnvironment.class),
                draft.optionalInteger("distance_to_closest_school", value.apply("distance_to_closest_school")),
                nullable(value.apply("panel_number")));
        Format format = new Format(
                nullable(value.apply("format")),
                draft.optionalEnum("type_classic_digital", value.apply("type_classic_digital"), DisplayType.class),
                draft.optionalInteger("illumination_type_id", value.apply("illumination_type_id")),
                draft.optionalInteger("number_of_slots", value.apply("number_of_slots")),
                nullable(value.apply("size_code")),
                nullable(value.apply("aspect_ratio_code")),
                draft.optionalInteger("pixel_height", value.apply("pixel_height")),
                draft.optionalInteger("pixel_width", value.apply("pixel_width")),
                draft.optionalEnum("t_size", value.apply("t_size"), SizeClass.class));
        Commercial commercial = new Commercial(
                draft.optionalDecimal("impact_weight", value.apply("impact_weight")),
                draft.optionalDecimal("production_rate_card", value.apply("production_rate_card")),
                draft.optionalEnum("pricing_grade", value.apply("pricing_grade"), PricingGrade.class),
                draft.optionalBoolean("premium", value.apply("premium")));
        FrameStatus status = draft.optionalEnum("status", value.apply("status"), FrameStatus.class);
        List<ExternalReference> references = externalReferences(value);
        FrameWriteInput input = new FrameWriteInput(
                null, status, nullable(value.apply("status_reason")), location, format, commercial, references);

        validator.validate(input).stream()
                .sorted(java.util.Comparator.comparing(violation -> violation.getPropertyPath().toString()))
                .forEach(violation -> draft.issue(
                        csvField(violation), constraintCode(violation), violation.getMessage()));
        FrameWriteRules.violations(input).forEach(violation -> draft.issue(
                csvField(violation.field()), violation.code(), violation.message()));

        Set<Long> linkedFrameIds = draft.linkedFrameIds(value.apply("linked_frame_ids"));
        if (frameId != null) {
            linkedFrameIds.remove(frameId);
        }
        draft.validValue = new ValidRow(line, frameId == null ? 0 : frameId,
                createdAt, modifiedAt, input, linkedFrameIds);
        return draft;
    }

    private Set<Long> findExistingFrameIds(List<RowDraft> drafts) {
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
            return Set.of();
        }
        return Set.copyOf(existingFrameLookup.findExisting(Set.copyOf(candidateIds)));
    }

    private void applyFormatRule(List<RowDraft> drafts) {
        Set<String> requested = drafts.stream()
                .map(draft -> draft.validValue)
                .filter(Objects::nonNull)
                .map(row -> row.input().format().formatCode())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<String> known = Set.copyOf(knownFormatLookup.findKnown(requested));
        drafts.stream()
                .filter(draft -> draft.validValue != null)
                .filter(draft -> draft.validValue.input().format().formatCode() != null)
                .filter(draft -> !known.contains(draft.validValue.input().format().formatCode()))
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

    private static void applyLinkRules(List<RowDraft> drafts, Set<Long> existing) {
        int previousIssueCount;
        do {
            previousIssueCount = issueCount(drafts);
            Map<Long, RowDraft> validById = validRowsById(drafts);
            for (RowDraft draft : validById.values()) {
                for (long linkedId : draft.validValue.linkedFrameIds()) {
                    if (!existing.contains(linkedId) && !validById.containsKey(linkedId)) {
                        draft.issue("linked_frame_ids", "LINKED_FRAME_NOT_FOUND",
                                "each linked frame must exist or be valid in this file");
                    }
                }
            }

            validById = validRowsById(drafts);
            Set<LinkPair> checked = new HashSet<>();
            for (RowDraft draft : validById.values()) {
                for (long linkedId : draft.validValue.linkedFrameIds()) {
                    RowDraft peer = validById.get(linkedId);
                    LinkPair pair = LinkPair.of(draft.frameId, linkedId);
                    if (peer != null && checked.add(pair)
                            && !peer.validValue.linkedFrameIds().contains(draft.frameId)) {
                        draft.issue("linked_frame_ids", "INCONSISTENT_LINKS",
                                "in-file linked frames must declare each other");
                        peer.issue("linked_frame_ids", "INCONSISTENT_LINKS",
                                "in-file linked frames must declare each other");
                    }
                }
            }
        } while (issueCount(drafts) > previousIssueCount);
    }

    private static int issueCount(List<RowDraft> drafts) {
        return drafts.stream().mapToInt(draft -> draft.issues.size()).sum();
    }

    private static Map<Long, RowDraft> validRowsById(List<RowDraft> drafts) {
        return drafts.stream()
                .filter(draft -> draft.frameId != null)
                .filter(draft -> draft.validValue != null)
                .filter(draft -> draft.issues.isEmpty())
                .collect(Collectors.toMap(
                        draft -> draft.frameId,
                        Function.identity(),
                        (first, ignored) -> first,
                        LinkedHashMap::new));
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

    private static List<LinkGroup> linkGroups(List<ValidRow> rows) {
        Map<Long, Set<Long>> graph = new LinkedHashMap<>();
        for (ValidRow row : rows) {
            graph.computeIfAbsent(row.frameId(), ignored -> new LinkedHashSet<>());
            for (long linkedId : row.linkedFrameIds()) {
                graph.computeIfAbsent(row.frameId(), ignored -> new LinkedHashSet<>()).add(linkedId);
                graph.computeIfAbsent(linkedId, ignored -> new LinkedHashSet<>()).add(row.frameId());
            }
        }

        List<LinkGroup> groups = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        for (long frameId : graph.keySet()) {
            if (!visited.add(frameId)) {
                continue;
            }
            Set<Long> group = new LinkedHashSet<>();
            ArrayDeque<Long> pending = new ArrayDeque<>();
            pending.add(frameId);
            while (!pending.isEmpty()) {
                long current = pending.removeFirst();
                group.add(current);
                for (long neighbour : graph.getOrDefault(current, Set.of())) {
                    if (visited.add(neighbour)) {
                        pending.addLast(neighbour);
                    }
                }
            }
            groups.add(new LinkGroup(group));
        }
        return List.copyOf(groups);
    }

    private static List<ExternalReference> externalReferences(Function<String, String> value) {
        List<ExternalReference> references = new ArrayList<>();
        addReference(references, ExternalSystem.PRICING, ExternalReferenceType.PRICE_ENTITY,
                value.apply("price_entity_id"));
        addReference(references, ExternalSystem.BROADSIGN, ExternalReferenceType.DISPLAY_UNIT,
                value.apply("broadsign_display_unit_id"));
        addReference(references, ExternalSystem.BROADSIGN, ExternalReferenceType.FRAME,
                value.apply("broadsign_frame_id"));
        addReference(references, ExternalSystem.BROADSIGN, ExternalReferenceType.DOMAIN,
                value.apply("broadsign_domain_id"));
        return references;
    }

    private static void addReference(
            List<ExternalReference> references, ExternalSystem system,
            ExternalReferenceType type, String rawValue) {
        String value = nullable(rawValue);
        if (value != null) {
            references.add(new ExternalReference(system, type, value));
        }
    }

    private static void validateHeaders(List<String> headers) {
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

    private static Map<String, Integer> headerIndexes(List<String> headers) {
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

    private static String nullable(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    private static String preferred(String first, String second) {
        return first == null ? second : first;
    }

    private static String constraintCode(ConstraintViolation<FrameWriteInput> violation) {
        String name = violation.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName();
        return switch (name) {
            case "NotBlank", "NotNull", "NonBlankValue" -> "REQUIRED";
            case "Size" -> "INVALID_LENGTH";
            case "DecimalPrecision" -> "INVALID_PRECISION";
            case "DecimalMax", "DecimalMin", "Max", "Min", "PositiveOrZero" -> "OUT_OF_RANGE";
            default -> "INVALID_VALUE";
        };
    }

    private static String csvField(ConstraintViolation<FrameWriteInput> violation) {
        return csvField(violation.getPropertyPath().toString());
    }

    private static String csvField(String path) {
        return switch (path) {
            case "statusReason" -> "status_reason";
            case "location.siteNo" -> "site_no";
            case "location.inventorySiteNo" -> "inventory_site_no";
            case "location.siteName" -> "station";
            case "location.address" -> "address";
            case "location.region" -> "region";
            case "location.countryCode" -> "country_code";
            case "location.town" -> "town";
            case "location.postcode" -> "postcode";
            case "location.coordinates.latitude" -> "latitude";
            case "location.coordinates.longitude" -> "longitude";
            case "location.distanceToClosestSchool" -> "distance_to_closest_school";
            case "location.panelNumber" -> "panel_number";
            case "format.formatCode" -> "format";
            case "format.displayType" -> "type_classic_digital";
            case "format.illuminationTypeId" -> "illumination_type_id";
            case "format.numberOfSlots" -> "number_of_slots";
            case "format.sizeCode" -> "size_code";
            case "format.aspectRatioCode" -> "aspect_ratio_code";
            case "format.pixelHeight" -> "pixel_height";
            case "format.pixelWidth" -> "pixel_width";
            case "format.sizeClass" -> "t_size";
            case "commercial.impactWeight" -> "impact_weight";
            case "commercial.productionRateCard" -> "production_rate_card";
            case "commercial.pricingGrade" -> "pricing_grade";
            case "commercial.premium" -> "premium";
            default -> path;
        };
    }

    public interface ExistingFrameLookup {
        Set<Long> findExisting(Set<Long> candidateIds);
    }

    public interface KnownFormatLookup {
        Set<String> findKnown(Set<String> candidateCodes);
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

    private record LinkPair(long lowerId, long upperId) {
        private static LinkPair of(long firstId, long secondId) {
            return firstId < secondId
                    ? new LinkPair(firstId, secondId)
                    : new LinkPair(secondId, firstId);
        }
    }

    private static final class RowDraft {
        private final long line;
        private final List<RowIssue> issues = new ArrayList<>();
        private Long frameId;
        private ValidRow validValue;

        private RowDraft(long line) {
            this.line = line;
        }

        private RowResult result() {
            if (issues.isEmpty() && validValue != null && frameId != null) {
                return validValue;
            }
            return new InvalidRow(line, frameId, issues);
        }

        private void issue(String field, String code, String message) {
            boolean alreadyPresent = issues.stream()
                    .anyMatch(issue -> Objects.equals(issue.field(), field) && issue.code().equals(code));
            if (!alreadyPresent) {
                issues.add(new RowIssue(line, frameId, field, code, message));
            }
        }

        private Long requiredLong(String field, String value) {
            if (value == null || value.isEmpty()) {
                issue(field, "REQUIRED", "must be supplied");
                return null;
            }
            try {
                return Long.valueOf(value);
            } catch (NumberFormatException exception) {
                issue(field, "INVALID_INTEGER", "must be a 64-bit integer");
                return null;
            }
        }

        private BigInteger optionalInteger(String field, String value) {
            if (value == null || value.isEmpty()) {
                return null;
            }
            try {
                return new BigInteger(value);
            } catch (NumberFormatException exception) {
                issue(field, "INVALID_INTEGER", "must be an integer");
                return null;
            }
        }

        private BigDecimal optionalDecimal(String field, String value) {
            if (value == null || value.isEmpty()) {
                return null;
            }
            try {
                return new BigDecimal(value);
            } catch (NumberFormatException exception) {
                issue(field, "INVALID_DECIMAL", "must be a decimal number");
                return null;
            }
        }

        private <E extends Enum<E>> E optionalEnum(String field, String value, Class<E> type) {
            if (value == null || value.isEmpty()) {
                return null;
            }
            try {
                return Enum.valueOf(type, value);
            } catch (IllegalArgumentException exception) {
                issue(field, "INVALID_VALUE", "must be a supported value");
                return null;
            }
        }

        private Boolean optionalBoolean(String field, String value) {
            if (value == null || value.isEmpty()) {
                return null;
            }
            return switch (value) {
                case "0" -> false;
                case "1" -> true;
                default -> {
                    issue(field, "INVALID_VALUE", "must be 0 or 1");
                    yield null;
                }
            };
        }

        private Instant requiredTime(String field, String value) {
            if (value == null || value.isEmpty()) {
                issue(field, "REQUIRED", "must be supplied");
                return null;
            }
            try {
                return LocalDateTime.parse(value, SOURCE_TIME).atZone(SOURCE_ZONE).toInstant();
            } catch (DateTimeException exception) {
                issue(field, "INVALID_TIMESTAMP", "must use yyyy-MM-dd HH:mm:ss Europe/London time");
                return null;
            }
        }

        private Coordinates coordinates(String latitude, String longitude) {
            boolean hasLatitude = latitude != null && !latitude.isEmpty();
            boolean hasLongitude = longitude != null && !longitude.isEmpty();
            if (!hasLatitude && !hasLongitude) {
                return null;
            }
            if (hasLatitude != hasLongitude) {
                issue(hasLatitude ? "longitude" : "latitude", "COORDINATE_PAIR_REQUIRED",
                        "latitude and longitude must be supplied together");
                return null;
            }
            BigDecimal parsedLatitude = optionalDecimal("latitude", latitude);
            BigDecimal parsedLongitude = optionalDecimal("longitude", longitude);
            return parsedLatitude == null || parsedLongitude == null
                    ? null
                    : new Coordinates(parsedLatitude, parsedLongitude);
        }

        private Set<Long> linkedFrameIds(String value) {
            Set<Long> links = new LinkedHashSet<>();
            if (value == null || value.isEmpty()) {
                return links;
            }
            for (String part : value.split(",", -1)) {
                if (part.isEmpty()) {
                    issue("linked_frame_ids", "INVALID_LINKED_FRAME_ID", "link IDs must be integers");
                    continue;
                }
                try {
                    long id = Long.parseLong(part);
                    if (id <= 0) {
                        issue("linked_frame_ids", "INVALID_LINKED_FRAME_ID", "link IDs must be positive integers");
                    } else {
                        links.add(id);
                    }
                } catch (NumberFormatException exception) {
                    issue("linked_frame_ids", "INVALID_LINKED_FRAME_ID", "link IDs must be integers");
                }
            }
            return links;
        }
    }
}
