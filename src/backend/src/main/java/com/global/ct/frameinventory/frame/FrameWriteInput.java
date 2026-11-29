package com.global.ct.frameinventory.frame;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;

public record FrameWriteInput(
        @Size(max = 500) String description,
        @NotNull FrameStatus status,
        @Size(max = 500) String statusReason,
        @NotNull @Valid Location location,
        @NotNull @Valid Format format,
        @NotNull @Valid Commercial commercial,
        List<@NotNull @Valid ExternalReference> externalReferences) {

    public FrameWriteInput {
        externalReferences = externalReferences == null ? List.of() : List.copyOf(externalReferences);
    }

    static FrameWriteInput fromNullableGroups(
            String description, FrameStatus status, String statusReason, Location location,
            Format format, Commercial commercial, List<ExternalReference> externalReferences) {
        return new FrameWriteInput(
                description,
                status,
                statusReason,
                location == null ? Location.empty() : location,
                format == null ? Format.empty() : format,
                commercial == null ? Commercial.empty() : commercial,
                externalReferences);
    }

    FrameLocation domainLocation() {
        return location.toDomain();
    }

    FrameFormat domainFormat() {
        return format.toDomain();
    }

    FrameCommercial domainCommercial() {
        return commercial.toDomain();
    }

    public record Location(
            @Size(max = 32) String siteNo,
            @Min(Long.MIN_VALUE) @Max(Long.MAX_VALUE) BigInteger inventorySiteNo,
            @Size(max = 128) String siteName,
            @Size(max = 255) String address,
            @Size(max = MAX_REGION_LENGTH) String region,
            @Size(max = 2)
            @Pattern(regexp = "(?s).*(?<! )", message = "must not end with a space") String countryCode,
            @Size(max = 128) String town,
            @Size(max = 16) String postcode,
            @Valid Coordinates coordinates,
            FrameEnvironment environment,
            @PositiveOrZero @Max(Integer.MAX_VALUE) BigInteger distanceToClosestSchool,
            @Size(max = 4) String panelNumber) {

        static final int MAX_REGION_LENGTH = 64;

        static Location empty() {
            return new Location(null, null, null, null, null, null, null, null, null, null, null, null);
        }

        FrameLocation toDomain() {
            return new FrameLocation(siteNo, inventorySiteNo == null ? null : inventorySiteNo.longValueExact(),
                    siteName, address, region, countryCode, town, postcode,
                    coordinates == null ? null : coordinates.toDomain(), environment,
                    intValue(distanceToClosestSchool), panelNumber);
        }
    }

    public record Coordinates(
            @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude) {

        GeoPoint toDomain() {
            return new GeoPoint(latitude.doubleValue(), longitude.doubleValue());
        }
    }

    public record Format(
            @Size(max = 32) String formatCode,
            DisplayType displayType,
            @Min(1) @Max(3) BigInteger illuminationTypeId,
            @PositiveOrZero @Max(Short.MAX_VALUE) BigInteger numberOfSlots,
            @Size(max = 16) String sizeCode,
            @Size(max = 64) String aspectRatioCode,
            @PositiveOrZero @Max(Integer.MAX_VALUE) BigInteger pixelHeight,
            @PositiveOrZero @Max(Integer.MAX_VALUE) BigInteger pixelWidth,
            SizeClass sizeClass) {

        static Format empty() {
            return new Format(null, null, null, null, null, null, null, null, null);
        }

        FrameFormat toDomain() {
            return new FrameFormat(formatCode, null, displayType,
                    illuminationTypeId == null ? null : illuminationTypeId.byteValueExact(),
                    numberOfSlots == null ? null : numberOfSlots.shortValueExact(),
                    sizeCode, aspectRatioCode, intValue(pixelHeight), intValue(pixelWidth), sizeClass);
        }
    }

    public record Commercial(
            @DecimalPrecision(integer = 8, fraction = 4) BigDecimal impactWeight,
            @DecimalPrecision(integer = 10, fraction = 2) BigDecimal productionRateCard,
            PricingGrade pricingGrade,
            Boolean premium) {

        static Commercial empty() {
            return new Commercial(null, null, null, null);
        }

        FrameCommercial toDomain() {
            return new FrameCommercial(
                    impactWeight == null ? null : impactWeight.setScale(4),
                    productionRateCard == null ? null : productionRateCard.setScale(2),
                    pricingGrade, premium);
        }
    }

    public record ExternalReference(
            @NotNull ExternalSystem system,
            @NotNull ExternalReferenceType type,
            @NonBlankValue @Size(max = 128) String value) {
    }

    private static Integer intValue(BigInteger value) {
        return value == null ? null : value.intValueExact();
    }
}
