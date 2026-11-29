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
        if (!isValidKind(system, type)) {
            throw new IllegalArgumentException("External Reference type must be valid for its system");
        }
    }

    static boolean isValidKind(ExternalSystem system, ExternalReferenceType type) {
        return switch (system) {
            case PRICING -> type == ExternalReferenceType.PRICE_ENTITY;
            case BROADSIGN -> type == ExternalReferenceType.DISPLAY_UNIT
                    || type == ExternalReferenceType.FRAME
                    || type == ExternalReferenceType.DOMAIN;
        };
    }
}
