package com.global.ct.frameinventory.frame;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public final class FrameFieldChanges {

    private FrameFieldChanges() {
    }

    public static List<FieldChange> between(Frame before, Frame after) {
        return between(values(before), values(after));
    }

    public static List<FieldChange> created(Frame frame) {
        return between(Map.of(), values(frame));
    }

    private static List<FieldChange> between(Map<String, Object> before, Map<String, Object> after) {
        List<FieldChange> changes = new ArrayList<>();
        var fields = new LinkedHashSet<>(after.keySet());
        fields.addAll(before.keySet());
        for (String field : fields) {
            add(changes, field, before.get(field), after.get(field));
        }
        return changes;
    }

    private static Map<String, Object> values(Frame frame) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("description", frame.description());
        values.put("status", frame.status());
        values.put("statusReason", frame.statusReason());
        locationValues(values, frame.location());
        formatValues(values, frame.format());
        commercialValues(values, frame.commercial());
        values.putAll(referenceValues(frame.externalReferences()));
        return values;
    }

    private static void locationValues(Map<String, Object> values, FrameLocation location) {
        values.put("location.siteNo", location.siteNo());
        values.put("location.inventorySiteNo", location.inventorySiteNo());
        values.put("location.siteName", location.siteName());
        values.put("location.address", location.address());
        values.put("location.region", location.region());
        values.put("location.countryCode", location.countryCode());
        values.put("location.town", location.town());
        values.put("location.postcode", location.postcode());
        GeoPoint point = location.coordinates();
        values.put("location.coordinates.latitude", point == null ? null : point.latitude());
        values.put("location.coordinates.longitude", point == null ? null : point.longitude());
        values.put("location.environment", location.environment());
        values.put("location.distanceToClosestSchool", location.distanceToClosestSchool());
        values.put("location.panelNumber", location.panelNumber());
    }

    private static void formatValues(Map<String, Object> values, FrameFormat format) {
        values.put("format.formatCode", format.formatCode());
        values.put("format.displayType", format.displayType());
        values.put("format.illuminationTypeId", format.illuminationTypeId());
        values.put("format.numberOfSlots", format.numberOfSlots());
        values.put("format.sizeCode", format.sizeCode());
        values.put("format.aspectRatioCode", format.aspectRatioCode());
        values.put("format.pixelHeight", format.pixelHeight());
        values.put("format.pixelWidth", format.pixelWidth());
        values.put("format.sizeClass", format.sizeClass());
    }

    private static void commercialValues(Map<String, Object> values, FrameCommercial commercial) {
        values.put("commercial.impactWeight", commercial.impactWeight());
        values.put("commercial.productionRateCard", commercial.productionRateCard());
        values.put("commercial.pricingGrade", commercial.pricingGrade());
        values.put("commercial.premium", commercial.premium());
    }

    private static Map<String, String> referenceValues(List<FrameExternalReference> references) {
        Map<String, String> values = new TreeMap<>();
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
