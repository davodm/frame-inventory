package com.global.ct.frameinventory.frame;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

record FrameResponse(
        long frameId,
        String description,
        FrameStatus status,
        String statusReason,
        Instant createdAt,
        Instant updatedAt,
        long version,
        Location location,
        Format format,
        Commercial commercial,
        List<ExternalReference> externalReferences,
        List<Long> linkedFrameIds) {

    static FrameResponse from(Frame frame) {
        return new FrameResponse(frame.frameId(), frame.description(), frame.status(),
                frame.statusReason(), frame.createdAt(), frame.updatedAt(), frame.version(),
                Location.from(frame.location()), Format.from(frame.format()),
                Commercial.from(frame.commercial()), frame.externalReferences().stream()
                        .sorted(Comparator.comparing((FrameExternalReference reference) ->
                                        reference.system().name())
                                .thenComparing(reference -> reference.type().name()))
                        .map(reference -> new ExternalReference(
                                reference.system(), reference.type(), reference.value()))
                        .toList(),
                frame.linkedFrameIds().stream().sorted().toList());
    }

    record Location(
            String siteNo,
            Long inventorySiteNo,
            String siteName,
            String address,
            String region,
            String countryCode,
            String town,
            String postcode,
            Coordinates coordinates,
            FrameEnvironment environment,
            Integer distanceToClosestSchool,
            String panelNumber) {

        private static Location from(FrameLocation location) {
            GeoPoint point = location.coordinates();
            return new Location(location.siteNo(), location.inventorySiteNo(), location.siteName(),
                    location.address(), location.region(), location.countryCode(), location.town(),
                    location.postcode(), point == null ? null : new Coordinates(
                            point.latitude(), point.longitude()),
                    location.environment(), location.distanceToClosestSchool(), location.panelNumber());
        }
    }

    record Coordinates(double latitude, double longitude) {
    }

    record Format(
            String formatCode,
            String sizeGroupCode,
            DisplayType displayType,
            Byte illuminationTypeId,
            Short numberOfSlots,
            String sizeCode,
            String aspectRatioCode,
            Integer pixelHeight,
            Integer pixelWidth,
            SizeClass sizeClass) {

        private static Format from(FrameFormat format) {
            return new Format(format.formatCode(), format.sizeGroupCode(), format.displayType(),
                    format.illuminationTypeId(), format.numberOfSlots(), format.sizeCode(),
                    format.aspectRatioCode(), format.pixelHeight(), format.pixelWidth(), format.sizeClass());
        }
    }

    record Commercial(
            BigDecimal impactWeight,
            BigDecimal productionRateCard,
            PricingGrade pricingGrade,
            Boolean premium) {

        private static Commercial from(FrameCommercial commercial) {
            return new Commercial(commercial.impactWeight(), commercial.productionRateCard(),
                    commercial.pricingGrade(), commercial.premium());
        }
    }

    record ExternalReference(ExternalSystem system, ExternalReferenceType type, String value) {
    }
}
