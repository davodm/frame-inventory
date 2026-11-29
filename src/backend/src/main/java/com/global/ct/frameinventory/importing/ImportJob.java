package com.global.ct.frameinventory.importing;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record ImportJob(
        Long id,
        String fileName,
        String actor,
        ImportJobStatus status,
        Instant requestedAt,
        Instant startedAt,
        Instant completedAt,
        int totalRows,
        int createdRows,
        int updatedRows,
        int unchangedRows,
        int invalidRows,
        int warningCount,
        String summary,
        List<ImportIssue> issues,
        boolean issuesTruncated,
        long version) {

    public ImportJob {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("fileName is required");
        }
        if (actor == null || actor.isBlank()) {
            throw new IllegalArgumentException("actor is required");
        }
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(requestedAt, "requestedAt");
        if (totalRows < 0 || createdRows < 0 || updatedRows < 0 || unchangedRows < 0
                || invalidRows < 0 || warningCount < 0) {
            throw new IllegalArgumentException("row counts must not be negative");
        }
        issues = List.copyOf(issues);
        if (issues.size() > 100) {
            throw new IllegalArgumentException("at most 100 issues may be stored");
        }
        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
    }
}
