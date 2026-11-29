package com.global.ct.frameinventory.frame;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record FrameChangeDraft(
        FrameChangeType type,
        FrameChangeSource source,
        String actor,
        Instant changedAt,
        Long importJobId,
        List<FieldChange> fieldChanges) {

    public FrameChangeDraft {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(source, "source");
        if (actor == null || actor.isBlank()) {
            throw new IllegalArgumentException("actor is required");
        }
        Objects.requireNonNull(changedAt, "changedAt");
        fieldChanges = List.copyOf(fieldChanges);
    }
}
