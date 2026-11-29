package com.global.ct.frameinventory.importing;

import java.util.List;

public final class CsvHeaderValidationException extends RuntimeException {

    private final List<HeaderIssue> issues;

    public CsvHeaderValidationException(List<HeaderIssue> issues) {
        super("CSV header is invalid");
        this.issues = List.copyOf(issues);
    }

    public List<HeaderIssue> issues() {
        return issues;
    }

    public record HeaderIssue(String field, String code, String message) {
    }
}
