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
import com.global.ct.frameinventory.importing.CsvFrameReader.InvalidRow;
import com.global.ct.frameinventory.importing.CsvFrameReader.RowIssue;
import com.global.ct.frameinventory.importing.CsvFrameReader.RowResult;
import com.global.ct.frameinventory.importing.CsvFrameReader.ValidRow;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import org.apache.commons.csv.CSVRecord;

final class CsvFrameRowMapper {

    private static final DateTimeFormatter SOURCE_TIME = DateTimeFormatter
            .ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final ZoneId SOURCE_ZONE = ZoneId.of("Europe/London");

    private final Validator validator;

    CsvFrameRowMapper(Validator validator) {
        this.validator = validator;
    }

    RowDraft mapRow(CSVRecord record, int expectedColumns, Map<String, Integer> indexes) {
        long line = record.getRecordNumber();
        RowDraft draft = new RowDraft(line);
        if (record.size() != expectedColumns) {
            int frameIdIndex = indexes.get("frame_id");
            if (frameIdIndex < record.size()) {
                draft.frameId = draft.requiredLong("frame_id", record.get(frameIdIndex));
            }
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

    static final class RowDraft {
        private final long line;
        final List<RowIssue> issues = new ArrayList<>();
        Long frameId;
        ValidRow validValue;

        private RowDraft(long line) {
            this.line = line;
        }

        RowResult result() {
            if (issues.isEmpty() && validValue != null && frameId != null) {
                return validValue;
            }
            return new InvalidRow(line, frameId, issues);
        }

        void issue(String field, String code, String message) {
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
