package com.global.ct.frameinventory.frame;

public class FrameAlreadyExistsException extends RuntimeException {

    public FrameAlreadyExistsException(long frameId) {
        super("Frame already exists: " + frameId);
    }
}
