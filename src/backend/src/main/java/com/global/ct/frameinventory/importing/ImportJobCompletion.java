package com.global.ct.frameinventory.importing;

import com.global.ct.frameinventory.common.RequestCorrelationFilter;
import jakarta.annotation.PreDestroy;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

@Component
class ImportJobCompletion {

    private static final Logger LOGGER = LoggerFactory.getLogger(ImportJobCompletion.class);
    private static final long FIRST_RETRY_MILLIS = 250;
    private static final long MAX_RETRY_MILLIS = 5_000;

    private final ImportJobStore jobs;
    private final ImportFileStorage files;
    private final Clock clock;
    private final ImportMetrics metrics;
    private final ScheduledExecutorService retries;

    @Autowired
    ImportJobCompletion(ImportJobStore jobs, ImportFileStorage files, Clock clock, ImportMetrics metrics) {
        this(jobs, files, clock, metrics, Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().name("frame-import-failure-retry").daemon().factory()));
    }

    ImportJobCompletion(ImportJobStore jobs, ImportFileStorage files, Clock clock, ImportMetrics metrics,
                        ScheduledExecutorService retries) {
        this.jobs = jobs;
        this.files = files;
        this.clock = clock;
        this.metrics = metrics;
        this.retries = retries;
    }

    void finish(ImportJob job, Path file, Duration elapsed) {
        files.delete(file);
        metrics.recordDuration(elapsed);
        recordOutcome(job, elapsed);
    }

    void fail(long jobId, Path file, Duration elapsed, Exception exception) {
        String traceId = Objects.requireNonNullElse(MDC.get(RequestCorrelationFilter.MDC_KEY), Long.toString(jobId));
        StackTraceElement[] stack = exception.getStackTrace();
        LOGGER.error("Import Job {} failed {}{}", jobId,
                exception.getClass().getName(), stack.length == 0 ? "" : " at " + stack[0]);
        metrics.recordDuration(elapsed);
        recordFailure(new FailedJob(jobId, file, traceId, elapsed), FIRST_RETRY_MILLIS);
    }

    private void recordFailure(FailedJob failed, long delayMillis) {
        if (retries.isShutdown()) {
            return;
        }
        Optional<ImportJob> updated;
        try {
            updated = jobs.failIfUnfinished(failed.id(), clock.instant(),
                    "Import failed unexpectedly. Reference: " + failed.traceId());
        } catch (DataAccessException | TransactionException exception) {
            LOGGER.warn("Import Job {} failure state could not be recorded after {}. Retry delay: {} ms",
                    failed.id(), exception.getClass().getSimpleName(), delayMillis);
            scheduleRetry(failed, delayMillis);
            return;
        }
        files.delete(failed.file());
        updated.ifPresent(job -> recordOutcome(job, failed.elapsed()));
    }

    private synchronized void scheduleRetry(FailedJob failed, long delayMillis) {
        if (!retries.isShutdown()) {
            retries.schedule(() -> {
                try (var job = MDC.putCloseable("importJobId", Long.toString(failed.id()));
                     var request = MDC.putCloseable(RequestCorrelationFilter.MDC_KEY, failed.traceId())) {
                    recordFailure(failed, Math.min(delayMillis * 2, MAX_RETRY_MILLIS));
                }
            }, delayMillis, TimeUnit.MILLISECONDS);
        }
    }

    @PreDestroy
    synchronized void stop() {
        retries.shutdownNow();
    }

    private void recordOutcome(ImportJob job, Duration elapsed) {
        metrics.recordRows(job);
        LOGGER.atInfo()
                .addKeyValue("status", job.status().name())
                .addKeyValue("durationMs", elapsed.toMillis())
                .addKeyValue("totalRows", job.totalRows())
                .addKeyValue("createdRows", job.createdRows())
                .addKeyValue("updatedRows", job.updatedRows())
                .addKeyValue("unchangedRows", job.unchangedRows())
                .addKeyValue("invalidRows", job.invalidRows())
                .addKeyValue("warningCount", job.warningCount())
                .log("Import job finished");
    }

    private record FailedJob(long id, Path file, String traceId, Duration elapsed) {
    }
}
