package com.global.ct.frameinventory.frame;

import java.math.BigDecimal;

public record FrameCommercial(
        BigDecimal impactWeight,
        BigDecimal productionRateCard,
        PricingGrade pricingGrade,
        Boolean premium) {
}
