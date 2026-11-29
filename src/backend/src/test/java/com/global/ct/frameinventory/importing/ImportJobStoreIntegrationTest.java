package com.global.ct.frameinventory.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.global.ct.frameinventory.MariaDbIntegrationTest;
import com.global.ct.frameinventory.frame.FieldChange;
import com.global.ct.frameinventory.frame.Frame;
import com.global.ct.frameinventory.frame.FrameChangeDraft;
import com.global.ct.frameinventory.frame.FrameChangeSource;
import com.global.ct.frameinventory.frame.FrameChangeType;
import com.global.ct.frameinventory.frame.FrameCommercial;
import com.global.ct.frameinventory.frame.FrameEnvironment;
import com.global.ct.frameinventory.frame.FrameFormat;
import com.global.ct.frameinventory.frame.FrameImportCandidate;
import com.global.ct.frameinventory.frame.FrameImportOutcome;
import com.global.ct.frameinventory.frame.FrameImportResult;
import com.global.ct.frameinventory.frame.FrameLocation;
import com.global.ct.frameinventory.frame.FrameSnapshot;
import com.global.ct.frameinventory.frame.FrameStatus;
import com.global.ct.frameinventory.frame.FrameStore;
import com.global.ct.frameinventory.frame.FrameWrite;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class ImportJobStoreIntegrationTest extends MariaDbIntegrationTest {

    @Autowired
    private ImportJobStore jobs;

    @Autowired
    private ImportJobRunner runner;

    @Autowired
    private ImportGroupTransaction transactions;

    @Autowired
    private FrameStore frames;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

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
        assertThat(jobs.failIfUnfinished(completed.id(), requestedAt.plusSeconds(3), "Late failure")).isEmpty();
        assertThat(jobs.find(running.id())).contains(completed);
    }

    @Test
    void startupRecoveryFailsInterruptedJobsAndRemovesTheirStagedUploads(@TempDir Path tempDirectory) throws Exception {
        Instant now = Instant.parse("2026-11-29T10:00:00Z");
        var storage = new ImportFileStorage(tempDirectory.toString());
        var recovery = new ImportRecovery(jobs, storage, Clock.fixed(now, ZoneOffset.UTC));
        ImportJob pending = jobs.createPending("pending.csv", "operator", now.minusSeconds(3));
        ImportJob running = jobs.createPending("running.csv", "operator", now.minusSeconds(2));
        jobs.markRunning(running.id(), now.minusSeconds(1));
        ImportJob completed = jobs.createPending("completed.csv", "operator", now.minusSeconds(4));
        jobs.markRunning(completed.id(), now.minusSeconds(3));
        jobs.complete(completed.id(), ImportJobStatus.SUCCEEDED, now.minusSeconds(2), "Import complete.");
        Path staged = storage.stage(new MockMultipartFile("file", "running.csv", "text/csv", new byte[]{1}));
        Path unrelated = Files.createFile(staged.resolveSibling("keep.txt"));

        recovery.run(new DefaultApplicationArguments());

        for (var job : List.of(pending, running)) {
            assertThat(jobs.find(job.id())).hasValueSatisfying(failed -> {
                assertThat(failed.status()).isEqualTo(ImportJobStatus.FAILED);
                assertThat(failed.completedAt()).isEqualTo(now);
                assertThat(failed.summary()).isEqualTo("Import interrupted by application restart.");
            });
        }
        assertThat(jobs.find(completed.id())).hasValueSatisfying(done -> {
            assertThat(done.status()).isEqualTo(ImportJobStatus.SUCCEEDED);
            assertThat(done.completedAt()).isEqualTo(now.minusSeconds(2));
        });
        assertThat(staged).doesNotExist();
        assertThat(unrelated).exists();
    }

    @Test
    void recoversAnAbandonedRunningJobAfterItsFailureUpdateIsRejected(@TempDir Path tempDirectory) throws Exception {
        Path staged = Files.writeString(tempDirectory.resolve("unreadable-import.csv"), "no CSV header");
        Instant now = Instant.now();
        ImportJob abandoned = jobs.createPending("abandoned.csv", "operator", now);
        ImportJob active = jobs.createPending("active.csv", "operator", now);
        jobs.markRunning(active.id(), now);
        jdbc.execute("""
                CREATE TRIGGER test_block_abandoned_import_failure BEFORE UPDATE ON import_job FOR EACH ROW
                BEGIN
                    IF NEW.id = %d AND NEW.status = 'FAILED' THEN
                        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Test failure update unavailable';
                    END IF;
                END
                """.formatted(abandoned.id()));
        boolean retained;
        try {
            runner.run(abandoned.id(), staged);
            assertThat(jobs.find(abandoned.id()).orElseThrow().status()).isEqualTo(ImportJobStatus.RUNNING);
            retained = Files.exists(staged);
        } finally {
            jdbc.execute("DROP TRIGGER test_block_abandoned_import_failure");
        }

        try {
            await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
                assertThat(jobs.find(abandoned.id())).hasValueSatisfying(done -> {
                    assertThat(done.status()).isEqualTo(ImportJobStatus.FAILED);
                    assertThat(done.completedAt()).isNotNull();
                    assertThat(done.summary()).startsWith("Import failed unexpectedly. Reference:");
                });
                assertThat(staged).doesNotExist();
            });
            assertThat(retained).isTrue();
            assertThat(jobs.find(active.id()).orElseThrow().status()).isEqualTo(ImportJobStatus.RUNNING);
        } finally {
            jobs.complete(active.id(), ImportJobStatus.SUCCEEDED, Instant.now(), "Import complete.");
        }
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
                        pending.id(), pending.actor(), List.of(candidate), Set.of()))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("RUNNING");

        assertThat(frames.findByFrameId(frameId)).isEmpty();
        ImportJob unchangedJob = jobs.find(pending.id()).orElseThrow();
        assertThat(unchangedJob.status()).isEqualTo(ImportJobStatus.PENDING);
        assertThat(unchangedJob.createdRows()).isZero();
        assertThat(unchangedJob.updatedRows()).isZero();
        assertThat(unchangedJob.unchangedRows()).isZero();
    }

    @Test
    void timestampsImportAfterTheEditThatHeldItsLock() throws Exception {
        long frameId = 2_200_003_002L;
        Instant baseTime = Instant.parse("2026-11-29T10:40:00Z");
        FrameSnapshot empty = FrameSnapshot.empty();
        Frame original = new Frame(frameId, null, FrameStatus.DRAFT, null, baseTime, baseTime, 0,
                locationIn("Original"), empty.format(), empty.commercial(), List.of(), Set.of());
        frames.save(new FrameWrite(original, new FrameChangeDraft(FrameChangeType.CREATED, FrameChangeSource.UI,
                "editor", null, List.of(new FieldChange("location.region", "Region", null, "Original")))));

        ImportJob pending = jobs.createPending("concurrent.csv", "importer", baseTime);
        ImportJob running = jobs.markRunning(pending.id(), baseTime.plusSeconds(1));
        FrameImportCandidate candidate = new FrameImportCandidate(frameId, baseTime, baseTime, FrameStatus.DRAFT, null,
                locationIn("Imported"), empty.format(), empty.commercial(), List.of(), Set.of());
        TransactionTemplate editTransaction = new TransactionTemplate(transactionManager);
        editTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        AtomicReference<Instant> lastTimeWhileLocked = new AtomicReference<>();

        try (var executor = Executors.newSingleThreadExecutor()) {
            var importing = editTransaction.execute(status -> {
                Instant editTime = baseTime.plusSeconds(2);
                Frame edited = new Frame(frameId, null, FrameStatus.DRAFT, null, baseTime, editTime, 0,
                        locationIn("Concurrent"), empty.format(), empty.commercial(), List.of(), Set.of());
                frames.save(new FrameWrite(edited, new FrameChangeDraft(FrameChangeType.UPDATED, FrameChangeSource.UI,
                        "editor", null,
                        List.of(new FieldChange("location.region", "Region", "Original", "Concurrent")))));

                var result = executor.submit(() -> transactions.apply(
                        running.id(), running.actor(), List.of(candidate), Set.of()));
                await().atMost(Duration.ofSeconds(8)).untilAsserted(() ->
                        assertThat(jdbc.queryForObject("""
                                SELECT COUNT(*) FROM information_schema.PROCESSLIST
                                WHERE DB = DATABASE() AND ID <> CONNECTION_ID()
                                  AND LOWER(INFO) LIKE 'select version from frame%for update%'
                                """, Integer.class)).isEqualTo(1));
                lastTimeWhileLocked.set(Instant.now().truncatedTo(ChronoUnit.MICROS));
                return result;
            });

            assertThat(importing.get(10, TimeUnit.SECONDS).outcomes()).containsEntry(frameId, FrameImportOutcome.UPDATED);
        }

        assertThat(frames.findByFrameId(frameId).orElseThrow().version()).isEqualTo(2);
        assertThat(frames.findHistory(frameId).getFirst()).satisfies(change -> {
            assertThat(change.source()).isEqualTo(FrameChangeSource.CSV_IMPORT);
            assertThat(change.changedAt()).isAfterOrEqualTo(lastTimeWhileLocked.get());
            assertThat(change.fieldChanges()).containsExactly(
                    new FieldChange("location.region", "Region", "Concurrent", "Imported"));
        });
    }

    private static FrameLocation locationIn(String region) {
        return new FrameLocation(null, null, null, null, region, null, null, null, null, null, null, null);
    }
}
