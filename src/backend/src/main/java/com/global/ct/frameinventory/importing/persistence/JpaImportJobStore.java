package com.global.ct.frameinventory.importing.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.global.ct.frameinventory.frame.FrameImportOutcome;
import com.global.ct.frameinventory.frame.FrameImportResult;
import com.global.ct.frameinventory.importing.ImportIssue;
import com.global.ct.frameinventory.importing.ImportJob;
import com.global.ct.frameinventory.importing.ImportJobNotFoundException;
import com.global.ct.frameinventory.importing.ImportJobStatus;
import com.global.ct.frameinventory.importing.ImportJobStore;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class JpaImportJobStore implements ImportJobStore {

    private final ImportJobJpaRepository jobs;
    private final ObjectMapper objectMapper;

    JpaImportJobStore(ImportJobJpaRepository jobs, ObjectMapper objectMapper) {
        this.jobs = jobs;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public ImportJob createPending(String fileName, String actor, Instant requestedAt) {
        return toDomain(jobs.saveAndFlush(new ImportJobEntity(
                fileName, actor, ImportJobStatus.PENDING, requestedAt)));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ImportJob> find(long jobId) {
        return jobs.findById(jobId).map(this::toDomain);
    }

    @Override
    @Transactional
    public ImportJob markRunning(long jobId, Instant startedAt) {
        ImportJobEntity job = locked(jobId);
        requireStatus(job, ImportJobStatus.PENDING);
        job.setStatus(ImportJobStatus.RUNNING);
        job.setStartedAt(startedAt);
        return toDomain(jobs.saveAndFlush(job));
    }

    @Override
    @Transactional
    public ImportJob recordValidation(
            long jobId, int totalRows, int invalidRows, int warningCount,
            List<ImportIssue> issues, boolean issuesTruncated) {
        ImportJobEntity job = locked(jobId);
        requireStatus(job, ImportJobStatus.RUNNING);
        job.setTotalRows(totalRows);
        job.setInvalidRows(invalidRows);
        job.setWarningCount(warningCount);
        job.setIssues(writeIssues(issues));
        job.setIssuesTruncated(issuesTruncated);
        return toDomain(jobs.saveAndFlush(job));
    }

    @Override
    @Transactional
    public ImportJob recordOutcomes(long jobId, FrameImportResult result) {
        ImportJobEntity job = locked(jobId);
        requireStatus(job, ImportJobStatus.RUNNING);
        job.addCreatedRows(count(result, FrameImportOutcome.CREATED));
        job.addUpdatedRows(count(result, FrameImportOutcome.UPDATED));
        job.addUnchangedRows(count(result, FrameImportOutcome.UNCHANGED));
        return toDomain(jobs.saveAndFlush(job));
    }

    @Override
    @Transactional
    public ImportJob complete(long jobId, ImportJobStatus status, Instant completedAt, String summary) {
        if (status != ImportJobStatus.SUCCEEDED && status != ImportJobStatus.COMPLETED_WITH_ERRORS) {
            throw new IllegalArgumentException("completion status must be successful");
        }
        ImportJobEntity job = locked(jobId);
        requireStatus(job, ImportJobStatus.RUNNING);
        job.setStatus(status);
        job.setCompletedAt(completedAt);
        job.setSummary(summary);
        return toDomain(jobs.saveAndFlush(job));
    }

    @Override
    @Transactional
    public Optional<ImportJob> failIfUnfinished(long jobId, Instant completedAt, String summary) {
        return jobs.findLockedById(jobId)
                .filter(job -> job.getStatus() == ImportJobStatus.PENDING
                        || job.getStatus() == ImportJobStatus.RUNNING)
                .map(job -> {
                    fail(job, completedAt, summary);
                    return toDomain(jobs.saveAndFlush(job));
                });
    }

    @Override
    @Transactional
    public int failInterrupted(Instant completedAt, String summary) {
        List<ImportJobEntity> interrupted = jobs.findByStatusIn(
                EnumSet.of(ImportJobStatus.PENDING, ImportJobStatus.RUNNING));
        interrupted.forEach(job -> fail(job, completedAt, summary));
        jobs.saveAllAndFlush(interrupted);
        return interrupted.size();
    }

    private ImportJobEntity locked(long jobId) {
        return jobs.findLockedById(jobId).orElseThrow(() -> new ImportJobNotFoundException(jobId));
    }

    private static void requireStatus(ImportJobEntity job, ImportJobStatus expected) {
        if (job.getStatus() != expected) {
            throw new IllegalStateException("Import Job must be " + expected);
        }
    }

    private static int count(FrameImportResult result, FrameImportOutcome outcome) {
        return (int) result.outcomes().values().stream().filter(outcome::equals).count();
    }

    private static void fail(ImportJobEntity job, Instant completedAt, String summary) {
        job.setStatus(ImportJobStatus.FAILED);
        job.setCompletedAt(completedAt);
        job.setSummary(summary);
    }

    private ImportJob toDomain(ImportJobEntity job) {
        return new ImportJob(
                job.getId(), job.getFileName(), job.getActor(), job.getStatus(), job.getRequestedAt(),
                job.getStartedAt(), job.getCompletedAt(), job.getTotalRows(), job.getCreatedRows(),
                job.getUpdatedRows(), job.getUnchangedRows(), job.getInvalidRows(), job.getWarningCount(),
                job.getSummary(), readIssues(job.getIssues()), job.isIssuesTruncated(), job.getVersion());
    }

    private String writeIssues(List<ImportIssue> issues) {
        try {
            return objectMapper.writeValueAsString(issues);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Could not serialize Import Job issues", exception);
        }
    }

    private List<ImportIssue> readIssues(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<>() { });
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not deserialize Import Job issues", exception);
        }
    }
}
