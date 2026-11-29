package com.global.ct.frameinventory.importing;

import java.time.Instant;
import java.util.List;

record ImportResponse(
        long id,
        String fileName,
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
        boolean issuesTruncated) {

    static ImportResponse from(ImportJob job) {
        return new ImportResponse(
                job.id(), job.fileName(), job.status(), job.requestedAt(), job.startedAt(),
                job.completedAt(), job.totalRows(), job.createdRows(), job.updatedRows(),
                job.unchangedRows(), job.invalidRows(), job.warningCount(), job.summary(),
                job.issues(), job.issuesTruncated());
    }
}
