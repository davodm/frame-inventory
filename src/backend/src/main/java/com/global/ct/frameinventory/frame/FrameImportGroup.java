package com.global.ct.frameinventory.frame;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public record FrameImportGroup(
        List<FrameImportCandidate> candidates,
        String actor,
        long importJobId,
        Set<String> formatCodes) {

    public FrameImportGroup {
        candidates = List.copyOf(candidates);
        formatCodes = Set.copyOf(formatCodes);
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
        if (importJobId <= 0) {
            throw new IllegalArgumentException("importJobId must be positive");
        }
    }
}
