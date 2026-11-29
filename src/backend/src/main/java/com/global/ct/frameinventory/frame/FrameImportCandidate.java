package com.global.ct.frameinventory.frame;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record FrameImportCandidate(
        long frameId,
        Instant sourceCreatedAt,
        Instant sourceModifiedAt,
        FrameStatus status,
        String statusReason,
        FrameLocation location,
        FrameFormat format,
        FrameCommercial commercial,
        List<FrameExternalReference> externalReferences,
        Set<Long> linkedFrameIds) {

    public FrameImportCandidate {
        if (frameId <= 0) {
            throw new IllegalArgumentException("frameId must be positive");
        }
        Objects.requireNonNull(sourceCreatedAt, "sourceCreatedAt");
        Objects.requireNonNull(sourceModifiedAt, "sourceModifiedAt");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(commercial, "commercial");
        externalReferences = List.copyOf(externalReferences);
        linkedFrameIds = Set.copyOf(linkedFrameIds);
        if (linkedFrameIds.contains(frameId)) {
            throw new IllegalArgumentException("A frame cannot link to itself");
        }
    }

    public static FrameImportCandidate from(
            long frameId,
            Instant sourceCreatedAt,
            Instant sourceModifiedAt,
            FrameWriteInput input,
            Set<Long> linkedFrameIds) {
        return new FrameImportCandidate(
                frameId,
                sourceCreatedAt,
                sourceModifiedAt,
                input.status(),
                input.statusReason(),
                input.domainLocation(),
                input.domainFormat(),
                input.domainCommercial(),
                input.externalReferences().stream()
                        .map(reference -> new FrameExternalReference(
                                reference.system(), reference.type(), reference.value()))
                        .toList(),
                linkedFrameIds);
    }
}
