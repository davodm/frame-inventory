package com.global.ct.frameinventory.frame;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

public final class ChangeDetector {

    private static final String LINK_PREFIX = "linkedFrameIds.";
    private static final String LINK_LABEL = "Linked frame";

    private static final List<AuditedField> FIELDS = List.of(
            new AuditedField("description", "Description", FrameSnapshot::description),
            new AuditedField("status", "Status", FrameSnapshot::status),
            new AuditedField("statusReason", "Status reason", FrameSnapshot::statusReason),
            new AuditedField("location.siteNo", "Site number", snapshot -> snapshot.location().siteNo()),
            new AuditedField("location.inventorySiteNo", "Inventory site number",
                    snapshot -> snapshot.location().inventorySiteNo()),
            new AuditedField("location.siteName", "Site name", snapshot -> snapshot.location().siteName()),
            new AuditedField("location.address", "Address", snapshot -> snapshot.location().address()),
            new AuditedField("location.region", "Region", snapshot -> snapshot.location().region()),
            new AuditedField("location.countryCode", "Country code", snapshot -> snapshot.location().countryCode()),
            new AuditedField("location.town", "Town / city", snapshot -> snapshot.location().town()),
            new AuditedField("location.postcode", "Postcode", snapshot -> snapshot.location().postcode()),
            new AuditedField("location.coordinates.latitude", "Latitude",
                    snapshot -> coordinate(snapshot.location().coordinates(), GeoPoint::latitude)),
            new AuditedField("location.coordinates.longitude", "Longitude",
                    snapshot -> coordinate(snapshot.location().coordinates(), GeoPoint::longitude)),
            new AuditedField("location.environment", "Environment", snapshot -> snapshot.location().environment()),
            new AuditedField("location.distanceToClosestSchool", "Distance to closest school (m)",
                    snapshot -> snapshot.location().distanceToClosestSchool()),
            new AuditedField("location.panelNumber", "Panel number", snapshot -> snapshot.location().panelNumber()),
            new AuditedField("format.formatCode", "Format", snapshot -> snapshot.format().formatCode()),
            new AuditedField("format.displayType", "Display type", snapshot -> snapshot.format().displayType()),
            new AuditedField("format.illuminationTypeId", "Illumination", snapshot -> snapshot.format().illuminationTypeId()),
            new AuditedField("format.numberOfSlots", "Number of slots", snapshot -> snapshot.format().numberOfSlots()),
            new AuditedField("format.sizeCode", "Size code", snapshot -> snapshot.format().sizeCode()),
            new AuditedField("format.aspectRatioCode", "Aspect ratio code", snapshot -> snapshot.format().aspectRatioCode()),
            new AuditedField("format.pixelHeight", "Pixel height", snapshot -> snapshot.format().pixelHeight()),
            new AuditedField("format.pixelWidth", "Pixel width", snapshot -> snapshot.format().pixelWidth()),
            new AuditedField("format.sizeClass", "Size class", snapshot -> snapshot.format().sizeClass()),
            new AuditedField("commercial.impactWeight", "Impact weight", snapshot -> snapshot.commercial().impactWeight()),
            new AuditedField("commercial.productionRateCard", "Production rate card",
                    snapshot -> snapshot.commercial().productionRateCard()),
            new AuditedField("commercial.pricingGrade", "Pricing grade", snapshot -> snapshot.commercial().pricingGrade()),
            new AuditedField("commercial.premium", "Premium", snapshot -> snapshot.commercial().premium()),
            reference(ExternalSystem.BROADSIGN, ExternalReferenceType.DISPLAY_UNIT, "Broadsign display unit ID"),
            reference(ExternalSystem.BROADSIGN, ExternalReferenceType.DOMAIN, "Broadsign domain ID"),
            reference(ExternalSystem.BROADSIGN, ExternalReferenceType.FRAME, "Broadsign frame ID"),
            reference(ExternalSystem.PRICING, ExternalReferenceType.PRICE_ENTITY, "Price entity ID"));

    private static final Map<String, String> LABELS = FIELDS.stream()
            .collect(Collectors.toUnmodifiableMap(AuditedField::key, AuditedField::label));

    private ChangeDetector() {
    }

    public static List<FieldChange> detect(FrameSnapshot before, FrameSnapshot after) {
        List<FieldChange> changes = new ArrayList<>();
        for (AuditedField field : FIELDS) {
            Object from = field.value().apply(before);
            Object to = field.value().apply(after);
            if (!equal(from, to)) {
                changes.add(new FieldChange(field.key(), field.label(), auditValue(from), auditValue(to)));
            }
        }
        changes.addAll(detectLinks(before.linkedFrameIds(), after.linkedFrameIds()));
        return List.copyOf(changes);
    }

    public static List<FieldChange> detectLinks(Set<Long> before, Set<Long> after) {
        Set<Long> removed = new TreeSet<>(before);
        removed.removeAll(after);
        Set<Long> added = new TreeSet<>(after);
        added.removeAll(before);

        List<FieldChange> changes = new ArrayList<>();
        for (long id : removed) {
            String value = Long.toString(id);
            changes.add(new FieldChange(LINK_PREFIX + value, LINK_LABEL, value, null));
        }
        for (long id : added) {
            String value = Long.toString(id);
            changes.add(new FieldChange(LINK_PREFIX + value, LINK_LABEL, null, value));
        }
        return List.copyOf(changes);
    }

    public static String labelFor(String field) {
        if (field.startsWith(LINK_PREFIX)
                && field.substring(LINK_PREFIX.length()).matches("[1-9][0-9]*")) {
            return LINK_LABEL;
        }
        return LABELS.getOrDefault(field, field);
    }

    private static AuditedField reference(ExternalSystem system, ExternalReferenceType type, String label) {
        return new AuditedField("externalReferences." + system + "." + type, label,
                snapshot -> snapshot.externalReferences().stream()
                        .filter(reference -> reference.system() == system && reference.type() == type)
                        .map(FrameExternalReference::value)
                        .findFirst()
                        .orElse(null));
    }

    private static Double coordinate(GeoPoint point, ToDoubleFunction<GeoPoint> axis) {
        return point == null ? null : axis.applyAsDouble(point);
    }

    private static boolean equal(Object from, Object to) {
        return from instanceof BigDecimal oldDecimal && to instanceof BigDecimal newDecimal
                ? oldDecimal.compareTo(newDecimal) == 0
                : Objects.equals(from, to);
    }

    private static String auditValue(Object value) {
        return value instanceof BigDecimal decimal ? decimal.toPlainString() : Objects.toString(value, null);
    }

    private record AuditedField(String key, String label, Function<FrameSnapshot, ?> value) {
    }
}
