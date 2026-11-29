package com.global.ct.frameinventory.frame;

import java.time.Instant;
import java.util.List;

public record FrameChange(
        long id,
        long frameId,
        long frameVersion,
        FrameChangeType type,
        FrameChangeSource source,
        String actor,
        Instant changedAt,
        Long importJobId,
        List<FieldChange> fieldChanges) {

    public FrameChange {
        fieldChanges = List.copyOf(fieldChanges);
    }
}
