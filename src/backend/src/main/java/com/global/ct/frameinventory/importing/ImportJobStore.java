package com.global.ct.frameinventory.importing;

import com.global.ct.frameinventory.frame.FrameImportResult;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ImportJobStore {

    ImportJob createPending(String fileName, String actor, Instant requestedAt);

    Optional<ImportJob> find(long jobId);

    ImportJob markRunning(long jobId, Instant startedAt);

    ImportJob recordValidation(
            long jobId,
            int totalRows,
            int invalidRows,
            int warningCount,
            List<ImportIssue> issues,
            boolean issuesTruncated);

    ImportJob recordOutcomes(long jobId, FrameImportResult result);

    ImportJob complete(long jobId, ImportJobStatus status, Instant completedAt, String summary);

    Optional<ImportJob> failIfUnfinished(long jobId, Instant completedAt, String summary);

    int failInterrupted(Instant completedAt, String summary);
}
