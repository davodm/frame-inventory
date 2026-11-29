package com.global.ct.frameinventory.frame;

public final class FrameImportConflictException extends RuntimeException {

    public FrameImportConflictException() {
        super("Frame links changed while the import group was being locked");
    }
}
