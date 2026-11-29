package com.global.ct.frameinventory.frame;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ChangeDetectorTest {

    @Test
    void recordsPopulatedInitialValuesInFieldOrder() {
        FrameSnapshot after = snapshot("Description text", FrameStatus.DRAFT, new BigDecimal("1.00"),
                List.of(reference(ExternalSystem.PRICING, ExternalReferenceType.PRICE_ENTITY, "007")),
                Set.of(21L));

        assertThat(ChangeDetector.detect(FrameSnapshot.empty(), after)).containsExactly(
                new FieldChange("description", "Description", null, "Description text"),
                new FieldChange("status", "Status", null, "DRAFT"),
                new FieldChange("commercial.impactWeight", "Impact weight", null, "1.00"),
                new FieldChange("externalReferences.PRICING.PRICE_ENTITY", "Price entity ID", null, "007"),
                new FieldChange("linkedFrameIds.21", "Linked frame", null, "21"));
    }

    @Test
    void detectsClearsAndOrdersReferenceAndLinkChanges() {
        FrameSnapshot before = snapshot("Cleared", FrameStatus.DRAFT, null,
                List.of(reference(ExternalSystem.PRICING, ExternalReferenceType.PRICE_ENTITY, "Cleared"),
                        reference(ExternalSystem.BROADSIGN, ExternalReferenceType.FRAME, "Old ID")),
                Set.of(30L, 10L, 20L));
        FrameSnapshot after = snapshot(null, FrameStatus.DRAFT, null,
                List.of(reference(ExternalSystem.BROADSIGN, ExternalReferenceType.FRAME, "New ID")),
                Set.of(30L, 4L, 2L));

        assertThat(ChangeDetector.detect(before, after)).containsExactly(
                new FieldChange("description", "Description", "Cleared", null),
                new FieldChange("externalReferences.BROADSIGN.FRAME", "Broadsign frame ID", "Old ID", "New ID"),
                new FieldChange("externalReferences.PRICING.PRICE_ENTITY", "Price entity ID", "Cleared", null),
                new FieldChange("linkedFrameIds.10", "Linked frame", "10", null),
                new FieldChange("linkedFrameIds.20", "Linked frame", "20", null),
                new FieldChange("linkedFrameIds.2", "Linked frame", null, "2"),
                new FieldChange("linkedFrameIds.4", "Linked frame", null, "4"));
    }

    @Test
    void ignoresDecimalScaleAndReferenceOrder() {
        FrameExternalReference pricing = reference(ExternalSystem.PRICING, ExternalReferenceType.PRICE_ENTITY, "007");
        FrameExternalReference frame = reference(ExternalSystem.BROADSIGN, ExternalReferenceType.FRAME, "A");
        FrameSnapshot before = snapshot(null, FrameStatus.LIVE, new BigDecimal("1.0000"),
                List.of(pricing, frame), Set.of());
        FrameSnapshot after = snapshot(null, FrameStatus.LIVE, BigDecimal.ONE,
                List.of(frame, pricing), Set.of());

        assertThat(ChangeDetector.detect(before, after)).isEmpty();
    }

    private static FrameSnapshot snapshot(
            String description, FrameStatus status, BigDecimal impactWeight,
            List<FrameExternalReference> references, Set<Long> links) {
        FrameSnapshot empty = FrameSnapshot.empty();
        return new FrameSnapshot(description, status, null, empty.location(), empty.format(),
                new FrameCommercial(impactWeight, null, null, null), references, links);
    }

    private static FrameExternalReference reference(ExternalSystem system, ExternalReferenceType type, String value) {
        return new FrameExternalReference(system, type, value);
    }
}
