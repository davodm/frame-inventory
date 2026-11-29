package com.global.ct.frameinventory.frame;

import java.util.Objects;

public record FrameExternalReference(
        ExternalSystem system,
        ExternalReferenceType type,
        String value) {

    public FrameExternalReference {
        Objects.requireNonNull(system, "system");
        Objects.requireNonNull(type, "type");
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("external reference value is required");
        }
        if (system == ExternalSystem.PRICING
                && type != ExternalReferenceType.PRICE_ENTITY) {
            throw new IllegalArgumentException("Pricing references must use PRICE_ENTITY");
        }
        if (system == ExternalSystem.BROADSIGN
                && type == ExternalReferenceType.PRICE_ENTITY) {
            throw new IllegalArgumentException("Broadsign references cannot use PRICE_ENTITY");
        }
    }
}
