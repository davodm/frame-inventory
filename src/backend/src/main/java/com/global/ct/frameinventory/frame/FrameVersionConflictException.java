package com.global.ct.frameinventory.frame;

public class FrameVersionConflictException extends RuntimeException {

    public FrameVersionConflictException(long frameId) {
        super("No supplied version matches frame " + frameId);
    }

    public FrameVersionConflictException(long frameId, long expected, long actual) {
        super("Frame %d version conflict: expected %d but was %d"
                .formatted(frameId, expected, actual));
    }
}
