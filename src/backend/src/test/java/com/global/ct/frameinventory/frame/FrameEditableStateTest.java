package com.global.ct.frameinventory.frame;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FrameEditableStateTest {

    @Test
    void normalisesDecimalsReferenceOrderAndDerivedFormatWhileComparingStatusAndLinks() {
        FrameExternalReference pricing =
                new FrameExternalReference(ExternalSystem.PRICING, ExternalReferenceType.PRICE_ENTITY, "001");
        FrameExternalReference broadsign =
                new FrameExternalReference(ExternalSystem.BROADSIGN, ExternalReferenceType.FRAME, "Ab");
        List<FrameExternalReference> storedReferences = List.of(pricing, broadsign);
        List<FrameExternalReference> submittedReferences = List.of(broadsign, pricing);
        Frame stored = frame("006", "1.0000", FrameStatus.DRAFT, storedReferences, Set.of(42L), 1);
        Frame submitted = frame(null, "1", FrameStatus.DRAFT, submittedReferences, Set.of(42L), 2);

        assertThat(FrameEditableState.same(stored, submitted)).isTrue();
        assertThat(FrameEditableState.same(stored,
                frame(null, "1", FrameStatus.LIVE, submittedReferences, Set.of(42L), 2))).isFalse();
        assertThat(FrameEditableState.same(stored,
                frame(null, "1", FrameStatus.DRAFT, submittedReferences, Set.of(43L), 2))).isFalse();
    }

    private static Frame frame(String sizeGroup, String weight, FrameStatus status,
            List<FrameExternalReference> references, Set<Long> links, long version) {
        return new Frame(1, null, status, null, Instant.EPOCH, Instant.ofEpochSecond(version), version,
                FrameSnapshot.empty().location(),
                new FrameFormat("6_SHEET", sizeGroup, null, null, null, null, null, null, null, null),
                new FrameCommercial(new BigDecimal(weight), null, null, null), references, links);
    }
}
