package com.global.ct.frameinventory.frame;

import java.util.List;
import java.util.Objects;
import java.util.Set;

public record FrameSnapshot(
        String description,
        FrameStatus status,
        String statusReason,
        FrameLocation location,
        FrameFormat format,
        FrameCommercial commercial,
        List<FrameExternalReference> externalReferences,
        Set<Long> linkedFrameIds) {

    private static final FrameSnapshot EMPTY = new FrameSnapshot(
            null, null, null,
            new FrameLocation(null, null, null, null, null, null, null, null, null, null, null, null),
            new FrameFormat(null, null, null, null, null, null, null, null, null, null),
            new FrameCommercial(null, null, null, null),
            List.of(), Set.of());

    public FrameSnapshot {
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(commercial, "commercial");
        externalReferences = List.copyOf(externalReferences);
        linkedFrameIds = Set.copyOf(linkedFrameIds);
    }

    public static FrameSnapshot from(Frame frame) {
        return new FrameSnapshot(frame.description(), frame.status(), frame.statusReason(),
                frame.location(), frame.format(), frame.commercial(), frame.externalReferences(), frame.linkedFrameIds());
    }

    public static FrameSnapshot empty() {
        return EMPTY;
    }
}
