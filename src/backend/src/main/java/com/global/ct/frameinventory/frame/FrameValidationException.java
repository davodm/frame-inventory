package com.global.ct.frameinventory.frame;

class FrameValidationException extends RuntimeException {

    private final String field;
    private final String code;

    FrameValidationException(String field, String code, String message) {
        super(message);
        this.field = field;
        this.code = code;
    }

    String field() {
        return field;
    }

    String code() {
        return code;
    }
}
