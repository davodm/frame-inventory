package com.global.ct.frameinventory.frame.persistence;

import com.global.ct.frameinventory.frame.PricingGrade;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.math.BigDecimal;

@Embeddable
class FrameCommercialEmbeddable {

    @Column(name = "impact_weight", table = "frame_commercial", precision = 12, scale = 4)
    private BigDecimal impactWeight;

    @Column(name = "production_rate_card", table = "frame_commercial", precision = 12, scale = 2)
    private BigDecimal productionRateCard;

    @Column(name = "pricing_grade", table = "frame_commercial", length = 32)
    @Enumerated(EnumType.STRING)
    private PricingGrade pricingGrade;

    @Column(table = "frame_commercial")
    private Boolean premium;

    protected FrameCommercialEmbeddable() {
    }

    BigDecimal getImpactWeight() {
        return impactWeight;
    }

    void setImpactWeight(BigDecimal impactWeight) {
        this.impactWeight = impactWeight;
    }

    BigDecimal getProductionRateCard() {
        return productionRateCard;
    }

    void setProductionRateCard(BigDecimal productionRateCard) {
        this.productionRateCard = productionRateCard;
    }

    PricingGrade getPricingGrade() {
        return pricingGrade;
    }

    void setPricingGrade(PricingGrade pricingGrade) {
        this.pricingGrade = pricingGrade;
    }

    Boolean getPremium() {
        return premium;
    }

    void setPremium(Boolean premium) {
        this.premium = premium;
    }
}
