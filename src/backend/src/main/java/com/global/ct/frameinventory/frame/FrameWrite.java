package com.global.ct.frameinventory.frame;

import java.util.Objects;

public record FrameWrite(Frame frame, FrameChangeDraft change) {

    public FrameWrite {
        Objects.requireNonNull(frame, "frame");
        Objects.requireNonNull(change, "change");
    }
}
