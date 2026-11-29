package com.global.ct.frameinventory.importing;

import com.global.ct.frameinventory.frame.Frame;
import com.global.ct.frameinventory.frame.FrameImportCandidate;
import com.global.ct.frameinventory.frame.FrameImportConflictException;
import com.global.ct.frameinventory.frame.FrameStore;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;

@Service
class ImportJobRunner {

    private static final int ISSUE_LIMIT = 100;
    private static final int LOOKUP_BATCH_SIZE = 500;
    private static final int MAX_GROUP_ATTEMPTS = 3;

    private final ImportJobStore jobs;
    private final CsvFrameReader reader;
    private final FrameStore frames;
    private final ImportGroupTransaction transactions;
    private final Clock clock;
    private final ImportJobCompletion completion;

    ImportJobRunner(
            ImportJobStore jobs,
            CsvFrameReader reader,
            FrameStore frames,
            ImportGroupTransaction transactions,
            Clock clock,
            ImportJobCompletion completion) {
        this.jobs = jobs;
        this.reader = reader;
        this.frames = frames;
        this.transactions = transactions;
        this.clock = clock;
        this.completion = completion;
    }

    void run(long jobId, Path file) {
        long started = System.nanoTime();
        ImportJob completed;
        try {
            ImportJob job = jobs.markRunning(jobId, clock.instant());
            Set<String> formatCodes = frames.findFormatCodes();
            CsvFrameReader.Result result;
            try (InputStream source = Files.newInputStream(file)) {
                result = reader.read(source, formatCodes);
            }

            List<CsvFrameReader.InvalidRow> invalidRows = result.rows().stream()
                    .filter(CsvFrameReader.InvalidRow.class::isInstance)
                    .map(CsvFrameReader.InvalidRow.class::cast)
                    .toList();
            List<ImportIssue> reportedIssues = invalidRows.stream()
                    .flatMap(row -> row.issues().stream().sorted(issueOrderWithinRow()))
                    .limit(ISSUE_LIMIT + 1L)
                    .map(issue -> new ImportIssue(
                            issue.line(), issue.frameId(), ImportIssueSeverity.ERROR,
                            issue.field(), issue.code(), issue.message()))
                    .toList();
            jobs.recordValidation(
                    jobId,
                    result.rows().size(),
                    invalidRows.size(),
                    0,
                    reportedIssues.subList(0, Math.min(reportedIssues.size(), ISSUE_LIMIT)),
                    reportedIssues.size() > ISSUE_LIMIT);

            List<CsvFrameReader.ValidRow> validRows = result.rows().stream()
                    .filter(CsvFrameReader.ValidRow.class::isInstance)
                    .map(CsvFrameReader.ValidRow.class::cast)
                    .toList();
            List<Frame> current = findCurrentFrames(validRows);
            for (List<CsvFrameReader.ValidRow> group : FrameImportPlanner.plan(result, current)) {
                List<FrameImportCandidate> candidates = group.stream()
                        .map(row -> FrameImportCandidate.from(
                                row.frameId(), row.createdAt(), row.modifiedAt(),
                                row.input(), row.linkedFrameIds()))
                        .toList();
                applyWithRetry(job, candidates, formatCodes);
            }

            ImportJob counted = jobs.find(jobId).orElseThrow(() -> new ImportJobNotFoundException(jobId));
            ImportJobStatus status = invalidRows.isEmpty()
                    ? ImportJobStatus.SUCCEEDED
                    : ImportJobStatus.COMPLETED_WITH_ERRORS;
            completed = jobs.complete(jobId, status, clock.instant(), summary(counted));
        } catch (IOException | RuntimeException exception) {
            completion.fail(jobId, file, Duration.ofNanos(System.nanoTime() - started), exception);
            return;
        }
        completion.finish(completed, file, Duration.ofNanos(System.nanoTime() - started));
    }

    private List<Frame> findCurrentFrames(List<CsvFrameReader.ValidRow> rows) {
        List<Long> ids = rows.stream().map(CsvFrameReader.ValidRow::frameId).sorted().toList();
        List<Frame> current = new ArrayList<>();
        for (int start = 0; start < ids.size(); start += LOOKUP_BATCH_SIZE) {
            int end = Math.min(ids.size(), start + LOOKUP_BATCH_SIZE);
            current.addAll(frames.findByFrameIds(ids.subList(start, end)));
        }
        return List.copyOf(current);
    }

    private void applyWithRetry(ImportJob job, List<FrameImportCandidate> candidates, Set<String> formatCodes) {
        for (int attempt = 1; attempt <= MAX_GROUP_ATTEMPTS; attempt++) {
            try {
                transactions.apply(job.id(), job.actor(), candidates, formatCodes);
                return;
            } catch (FrameImportConflictException | TransientDataAccessException exception) {
                if (attempt == MAX_GROUP_ATTEMPTS) {
                    throw exception;
                }
            }
        }
    }

    private static Comparator<CsvFrameReader.RowIssue> issueOrderWithinRow() {
        return Comparator.comparing(CsvFrameReader.RowIssue::field, Comparator.nullsLast(String::compareTo))
                .thenComparing(CsvFrameReader.RowIssue::code);
    }

    private static String summary(ImportJob job) {
        String outcomes = "Created %d, updated %d, unchanged %d"
                .formatted(job.createdRows(), job.updatedRows(), job.unchangedRows());
        return job.invalidRows() == 0
                ? outcomes + "; no invalid rows."
                : outcomes + "; %d invalid rows.".formatted(job.invalidRows());
    }
}
