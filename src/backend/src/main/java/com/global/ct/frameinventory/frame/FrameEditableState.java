package com.global.ct.frameinventory.frame;

import java.math.BigDecimal;
import java.util.Set;

public final class FrameEditableState {

    private FrameEditableState() {
    }

    public static boolean same(Frame first, Frame second) {
        return normalise(first).equals(normalise(second));
    }

    private static State normalise(Frame frame) {
        FrameFormat format = frame.format();
        FrameCommercial commercial = frame.commercial();
        return new State(frame.description(), frame.status(), frame.statusReason(), frame.location(),
                new FrameFormat(format.formatCode(), null, format.displayType(), format.illuminationTypeId(),
                        format.numberOfSlots(), format.sizeCode(), format.aspectRatioCode(), format.pixelHeight(),
                        format.pixelWidth(), format.sizeClass()),
                new FrameCommercial(numericValue(commercial.impactWeight()),
                        numericValue(commercial.productionRateCard()), commercial.pricingGrade(), commercial.premium()),
                Set.copyOf(frame.externalReferences()), frame.linkedFrameIds());
    }

    private static BigDecimal numericValue(BigDecimal value) {
        return value == null ? null : value.stripTrailingZeros();
    }

    private record State(
            String description,
            FrameStatus status,
            String statusReason,
            FrameLocation location,
            FrameFormat format,
            FrameCommercial commercial,
            Set<FrameExternalReference> references,
            Set<Long> linkedFrameIds) {
    }
}
