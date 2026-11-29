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

final class FrameRequestFields {

    private FrameRequestFields() {
    }

    static FrameService.WriteFrame toCommand(
            String description, FrameStatus status, String statusReason, Location location,
            Format format, Commercial commercial, List<ExternalReference> externalReferences) {
        return new FrameService.WriteFrame(
                description,
                status,
                statusReason,
                location == null
                        ? new FrameLocation(null, null, null, null, null, null,
                                null, null, null, null, null, null)
                        : location.toDomain(),
                format == null
                        ? new FrameFormat(null, null, null, null, null, null, null, null, null, null)
                        : format.toDomain(),
                commercial == null
                        ? new FrameCommercial(null, null, null, null)
                        : commercial.toDomain(),
                externalReferences == null ? List.of() : externalReferences.stream()
                        .map(reference -> new FrameService.ExternalReferenceInput(
                                reference.system(), reference.type(), reference.value()))
                        .toList());
    }

    record Location(
            @Size(max = 32) String siteNo,
            @Min(Long.MIN_VALUE) @Max(Long.MAX_VALUE) BigInteger inventorySiteNo,
            @Size(max = 128) String siteName,
            @Size(max = 255) String address,
            @Size(max = 64) String region,
            // MariaDB strips trailing spaces when reading a CHAR column.
            @Size(max = 2)
            @Pattern(regexp = "(?s).*(?<! )", message = "must not end with a space") String countryCode,
            @Size(max = 128) String town,
            @Size(max = 16) String postcode,
            @Valid Coordinates coordinates,
            FrameEnvironment environment,
            @PositiveOrZero @Max(Integer.MAX_VALUE) BigInteger distanceToClosestSchool,
            @Size(max = 4) String panelNumber) {

        FrameLocation toDomain() {
            return new FrameLocation(siteNo, inventorySiteNo == null ? null : inventorySiteNo.longValueExact(),
                    siteName, address, region,
                    countryCode, town, postcode, coordinates == null ? null : coordinates.toDomain(),
                    environment, intValue(distanceToClosestSchool), panelNumber);
        }
    }

    record Coordinates(
            @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude) {

        GeoPoint toDomain() {
            return new GeoPoint(latitude.doubleValue(), longitude.doubleValue());
        }
    }

    record Format(
            @Size(max = 32) String formatCode,
            DisplayType displayType,
            @Min(1) @Max(3) BigInteger illuminationTypeId,
            @PositiveOrZero @Max(Short.MAX_VALUE) BigInteger numberOfSlots,
            @Size(max = 16) String sizeCode,
            @Size(max = 64) String aspectRatioCode,
            @PositiveOrZero @Max(Integer.MAX_VALUE) BigInteger pixelHeight,
            @PositiveOrZero @Max(Integer.MAX_VALUE) BigInteger pixelWidth,
            SizeClass sizeClass) {

        FrameFormat toDomain() {
            return new FrameFormat(formatCode, null, displayType,
                    illuminationTypeId == null ? null : illuminationTypeId.byteValueExact(),
                    numberOfSlots == null ? null : numberOfSlots.shortValueExact(),
                    sizeCode, aspectRatioCode, intValue(pixelHeight), intValue(pixelWidth), sizeClass);
        }
    }

    record Commercial(
            @DecimalPrecision(integer = 8, fraction = 4) BigDecimal impactWeight,
            @DecimalPrecision(integer = 10, fraction = 2) BigDecimal productionRateCard,
            PricingGrade pricingGrade,
            Boolean premium) {

        FrameCommercial toDomain() {
            return new FrameCommercial(
                    impactWeight == null ? null : impactWeight.setScale(4),
                    productionRateCard == null ? null : productionRateCard.setScale(2),
                    pricingGrade, premium);
        }
    }

    record ExternalReference(
            @NotNull ExternalSystem system,
            @NotNull ExternalReferenceType type,
            @NonBlankValue @Size(max = 128) String value) {
    }

    private static Integer intValue(BigInteger value) {
        return value == null ? null : value.intValueExact();
    }
}
