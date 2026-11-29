package com.global.ct.frameinventory.frame;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record FrameImportGroup(
        List<FrameImportCandidate> candidates,
        String actor,
        Instant changedAt,
        long importJobId) {

    public FrameImportGroup {
        candidates = List.copyOf(candidates);
        if (candidates.isEmpty()) {
            throw new IllegalArgumentException("candidates must not be empty");
        }
        Set<Long> ids = new HashSet<>();
        if (candidates.stream().anyMatch(candidate -> !ids.add(candidate.frameId()))) {
            throw new IllegalArgumentException("candidate frame IDs must be unique");
        }
        if (actor == null || actor.isBlank()) {
            throw new IllegalArgumentException("actor is required");
        }
        Objects.requireNonNull(changedAt, "changedAt");
        if (importJobId <= 0) {
            throw new IllegalArgumentException("importJobId must be positive");
        }
    }
}
