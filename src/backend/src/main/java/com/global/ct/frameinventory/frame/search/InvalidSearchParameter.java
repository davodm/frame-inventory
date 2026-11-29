package com.global.ct.frameinventory.frame.search;

public final class InvalidSearchParameter extends RuntimeException {

    private final String parameter;

    public InvalidSearchParameter(String parameter, String message) {
        super(message);
        this.parameter = parameter;
    }

    public String parameter() {
        return parameter;
    }
}
