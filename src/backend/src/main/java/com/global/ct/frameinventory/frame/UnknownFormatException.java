package com.global.ct.frameinventory.frame;

public class UnknownFormatException extends RuntimeException {

    public UnknownFormatException(String formatCode) {
        super("Unknown format: " + formatCode);
    }
}
