package com.global.ct.frameinventory.frame;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record Frame(
        long frameId,
        String description,
        FrameStatus status,
        String statusReason,
        Instant createdAt,
        Instant updatedAt,
        long version,
        FrameLocation location,
        FrameFormat format,
        FrameCommercial commercial,
        List<FrameExternalReference> externalReferences,
        Set<Long> linkedFrameIds) {

    public Frame {
        if (frameId <= 0) {
            throw new IllegalArgumentException("frameId must be positive");
        }
        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(commercial, "commercial");
        externalReferences = List.copyOf(externalReferences);
        linkedFrameIds = Set.copyOf(linkedFrameIds);
        if (linkedFrameIds.contains(frameId)) {
            throw new IllegalArgumentException("A frame cannot link to itself");
        }
    }
}
