package com.global.ct.frameinventory.importing;

import java.util.Objects;

public record ImportIssue(
        Long line,
        Long frameId,
        ImportIssueSeverity severity,
        String field,
        String code,
        String message) {

    public ImportIssue {
        Objects.requireNonNull(severity, "severity");
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("code is required");
        }
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("message is required");
        }
    }
}
