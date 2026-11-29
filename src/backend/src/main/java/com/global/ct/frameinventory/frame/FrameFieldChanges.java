package com.global.ct.frameinventory.frame;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

final class FrameFieldChanges {

    private FrameFieldChanges() {
    }

    static List<FieldChange> between(Frame before, Frame after) {
        List<FieldChange> changes = new ArrayList<>();
        add(changes, "description", before.description(), after.description());
        add(changes, "statusReason", before.statusReason(), after.statusReason());
        locationChanges(changes, before.location(), after.location());
        formatChanges(changes, before.format(), after.format());
        commercialChanges(changes, before.commercial(), after.commercial());
        referenceChanges(changes, before.externalReferences(), after.externalReferences());
        return changes;
    }

    private static void locationChanges(List<FieldChange> changes, FrameLocation before, FrameLocation after) {
        add(changes, "location.siteNo", before.siteNo(), after.siteNo());
        add(changes, "location.inventorySiteNo", before.inventorySiteNo(), after.inventorySiteNo());
        add(changes, "location.siteName", before.siteName(), after.siteName());
        add(changes, "location.address", before.address(), after.address());
        add(changes, "location.region", before.region(), after.region());
        add(changes, "location.countryCode", before.countryCode(), after.countryCode());
        add(changes, "location.town", before.town(), after.town());
        add(changes, "location.postcode", before.postcode(), after.postcode());
        GeoPoint oldPoint = before.coordinates();
        GeoPoint newPoint = after.coordinates();
        add(changes, "location.coordinates.latitude", oldPoint == null ? null : oldPoint.latitude(),
                newPoint == null ? null : newPoint.latitude());
        add(changes, "location.coordinates.longitude", oldPoint == null ? null : oldPoint.longitude(),
                newPoint == null ? null : newPoint.longitude());
        add(changes, "location.environment", before.environment(), after.environment());
        add(changes, "location.distanceToClosestSchool", before.distanceToClosestSchool(),
                after.distanceToClosestSchool());
        add(changes, "location.panelNumber", before.panelNumber(), after.panelNumber());
    }

    private static void formatChanges(List<FieldChange> changes, FrameFormat before, FrameFormat after) {
        add(changes, "format.formatCode", before.formatCode(), after.formatCode());
        add(changes, "format.displayType", before.displayType(), after.displayType());
        add(changes, "format.illuminationTypeId", before.illuminationTypeId(), after.illuminationTypeId());
        add(changes, "format.numberOfSlots", before.numberOfSlots(), after.numberOfSlots());
        add(changes, "format.sizeCode", before.sizeCode(), after.sizeCode());
        add(changes, "format.aspectRatioCode", before.aspectRatioCode(), after.aspectRatioCode());
        add(changes, "format.pixelHeight", before.pixelHeight(), after.pixelHeight());
        add(changes, "format.pixelWidth", before.pixelWidth(), after.pixelWidth());
        add(changes, "format.sizeClass", before.sizeClass(), after.sizeClass());
    }

    private static void commercialChanges(
            List<FieldChange> changes, FrameCommercial before, FrameCommercial after) {
        add(changes, "commercial.impactWeight", before.impactWeight(), after.impactWeight());
        add(changes, "commercial.productionRateCard", before.productionRateCard(), after.productionRateCard());
        add(changes, "commercial.pricingGrade", before.pricingGrade(), after.pricingGrade());
        add(changes, "commercial.premium", before.premium(), after.premium());
    }

    private static void referenceChanges(
            List<FieldChange> changes, List<FrameExternalReference> before, List<FrameExternalReference> after) {
        Map<String, String> oldValues = referenceValues(before);
        Map<String, String> newValues = referenceValues(after);
        var fields = new TreeSet<>(oldValues.keySet());
        fields.addAll(newValues.keySet());
        for (String field : fields) {
            add(changes, field, oldValues.get(field), newValues.get(field));
        }
    }

    private static Map<String, String> referenceValues(List<FrameExternalReference> references) {
        Map<String, String> values = new HashMap<>();
        for (FrameExternalReference reference : references) {
            values.put("externalReferences." + reference.system() + "." + reference.type(), reference.value());
        }
        return values;
    }

    private static void add(List<FieldChange> changes, String field, Object before, Object after) {
        boolean equal = before instanceof BigDecimal oldDecimal && after instanceof BigDecimal newDecimal
                ? oldDecimal.compareTo(newDecimal) == 0
                : Objects.equals(before, after);
        if (!equal) {
            changes.add(new FieldChange(field, auditValue(before), auditValue(after)));
        }
    }

    private static String auditValue(Object value) {
        return value instanceof BigDecimal decimal ? decimal.toPlainString() : Objects.toString(value, null);
    }
}
