package com.global.ct.frameinventory.frame;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

record CreateFrameRequest(
        @Size(max = 500) String description,
        @NotNull FrameStatus status,
        @Size(max = 500) String statusReason,
        @Valid Location location,
        @Valid Format format,
        @Valid Commercial commercial,
        List<@NotNull @Valid ExternalReference> externalReferences) {

    FrameService.CreateFrame toCommand() {
        return new FrameService.CreateFrame(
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
            Long inventorySiteNo,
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
            @PositiveOrZero Integer distanceToClosestSchool,
            @Size(max = 4) String panelNumber) {

        FrameLocation toDomain() {
            return new FrameLocation(siteNo, inventorySiteNo, siteName, address, region,
                    countryCode, town, postcode, coordinates == null ? null : coordinates.toDomain(),
                    environment, distanceToClosestSchool, panelNumber);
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
            @Min(1) @Max(3) Byte illuminationTypeId,
            @PositiveOrZero Short numberOfSlots,
            @Size(max = 16) String sizeCode,
            @Size(max = 64) String aspectRatioCode,
            @PositiveOrZero Integer pixelHeight,
            @PositiveOrZero Integer pixelWidth,
            SizeClass sizeClass) {

        FrameFormat toDomain() {
            return new FrameFormat(formatCode, null, displayType, illuminationTypeId,
                    numberOfSlots, sizeCode, aspectRatioCode, pixelHeight, pixelWidth, sizeClass);
        }
    }

    record Commercial(
            @Digits(integer = 8, fraction = 4) BigDecimal impactWeight,
            @Digits(integer = 10, fraction = 2) BigDecimal productionRateCard,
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
            @NotBlank @Size(max = 128) String value) {
    }
}
