package com.global.ct.frameinventory.importing;

import java.time.Instant;
import java.util.Objects;

public record ImportJob(
        Long id,
        String fileName,
        ImportJobStatus status,
        Instant requestedAt,
        Instant startedAt,
        Instant completedAt,
        int totalRows,
        int succeededRows,
        int failedRows,
        String summary,
        long version) {

    public ImportJob {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("fileName is required");
        }
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(requestedAt, "requestedAt");
        if (totalRows < 0 || succeededRows < 0 || failedRows < 0) {
            throw new IllegalArgumentException("row counts must not be negative");
        }
        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
    }
}
