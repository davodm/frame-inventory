package com.global.ct.frameinventory.frame.search;

public final class SearchUnavailableException extends RuntimeException {

    SearchUnavailableException() {
        super("Search is temporarily unavailable");
    }

    public SearchUnavailableException(Throwable cause) {
        super("Search is temporarily unavailable", cause);
    }
}
