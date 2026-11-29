package com.global.ct.frameinventory.importing;

import static org.assertj.core.api.Assertions.assertThat;

import com.global.ct.frameinventory.MariaDbIntegrationTest;
import com.global.ct.frameinventory.frame.FrameCommercial;
import com.global.ct.frameinventory.frame.FrameEnvironment;
import com.global.ct.frameinventory.frame.FrameFormat;
import com.global.ct.frameinventory.frame.FrameImportCandidate;
import com.global.ct.frameinventory.frame.FrameImportOutcome;
import com.global.ct.frameinventory.frame.FrameImportResult;
import com.global.ct.frameinventory.frame.FrameLocation;
import com.global.ct.frameinventory.frame.FrameStatus;
import com.global.ct.frameinventory.frame.FrameStore;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ImportJobStoreIntegrationTest extends MariaDbIntegrationTest {

    @Autowired
    private ImportJobStore jobs;

    @Autowired
    private ImportGroupTransaction transactions;

    @Autowired
    private FrameStore frames;

    @Test
    void persistsTheLifecycleOutcomeCountsAndStructuredIssues() {
        Instant requestedAt = Instant.parse("2026-11-29T09:00:00Z");
        ImportJob pending = jobs.createPending("frames.csv", "CSV operator", requestedAt);
        ImportJob running = jobs.markRunning(pending.id(), requestedAt.plusSeconds(1));
        ImportIssue issue = new ImportIssue(
                7L, 2_000_000_007L, ImportIssueSeverity.ERROR,
                "latitude", "OUT_OF_RANGE", "must be between -90 and 90");

        jobs.recordValidation(running.id(), 4, 1, 0, List.of(issue), true);
        jobs.recordOutcomes(running.id(), new FrameImportResult(Map.of(
                1L, FrameImportOutcome.CREATED,
                2L, FrameImportOutcome.UPDATED,
                3L, FrameImportOutcome.UNCHANGED)));
        ImportJob completed = jobs.complete(
                running.id(), ImportJobStatus.COMPLETED_WITH_ERRORS,
                requestedAt.plusSeconds(2), "Created 1, updated 1, unchanged 1; 1 invalid.");

        assertThat(completed.status()).isEqualTo(ImportJobStatus.COMPLETED_WITH_ERRORS);
        assertThat(completed.actor()).isEqualTo("CSV operator");
        assertThat(completed.totalRows()).isEqualTo(4);
        assertThat(completed.createdRows()).isEqualTo(1);
        assertThat(completed.updatedRows()).isEqualTo(1);
        assertThat(completed.unchangedRows()).isEqualTo(1);
        assertThat(completed.invalidRows()).isEqualTo(1);
        assertThat(completed.issues()).containsExactly(issue);
        assertThat(completed.issuesTruncated()).isTrue();
        assertThat(jobs.find(running.id())).contains(completed);
    }

    @Test
    void failsInterruptedPendingAndRunningJobs() {
        Instant now = Instant.parse("2026-11-29T10:00:00Z");
        jobs.failInterrupted(now.minusSeconds(10), "test cleanup");
        ImportJob pending = jobs.createPending("pending.csv", "operator", now.minusSeconds(3));
        ImportJob running = jobs.createPending("running.csv", "operator", now.minusSeconds(2));
        jobs.markRunning(running.id(), now.minusSeconds(1));

        int count = jobs.failInterrupted(now, "Import interrupted by application restart.");

        assertThat(count).isEqualTo(2);
        assertThat(jobs.find(pending.id()).orElseThrow().status()).isEqualTo(ImportJobStatus.FAILED);
        assertThat(jobs.find(running.id()).orElseThrow().status()).isEqualTo(ImportJobStatus.FAILED);
    }

    @Test
    void rollsBackFrameHistoryAndOutcomeCountsAsOneGroupTransaction() {
        long frameId = 2_200_003_001L;
        Instant now = Instant.parse("2026-11-29T10:30:00Z");
        ImportJob pending = jobs.createPending("not-running.csv", "operator", now);
        FrameImportCandidate candidate = new FrameImportCandidate(
                frameId,
                now.minusSeconds(2),
                now.minusSeconds(1),
                FrameStatus.DRAFT,
                null,
                new FrameLocation(
                        null, null, null, null, null, null, null, null,
                        null, FrameEnvironment.ROADSIDE, null, null),
                new FrameFormat(null, null, null, null, null, null, null, null, null, null),
                new FrameCommercial(null, null, null, null),
                List.of(),
                java.util.Set.of());

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> transactions.apply(
                        pending.id(), pending.actor(), now, List.of(candidate)))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("RUNNING");

        assertThat(frames.findByFrameId(frameId)).isEmpty();
        ImportJob unchangedJob = jobs.find(pending.id()).orElseThrow();
        assertThat(unchangedJob.status()).isEqualTo(ImportJobStatus.PENDING);
        assertThat(unchangedJob.createdRows()).isZero();
        assertThat(unchangedJob.updatedRows()).isZero();
        assertThat(unchangedJob.unchangedRows()).isZero();
    }
}
