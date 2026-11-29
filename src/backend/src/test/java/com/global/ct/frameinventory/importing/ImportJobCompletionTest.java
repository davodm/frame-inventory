package com.global.ct.frameinventory.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

class ImportJobCompletionTest {

    private static final long JOB_ID = 42L;
    private static final Instant NOW = Instant.parse("2026-11-29T10:00:00Z");
    private static final Path STAGED = Path.of("staged.csv");
    private static final String SUMMARY = "Import failed unexpectedly. Reference: 42";

    private final ImportJobStore jobs = mock(ImportJobStore.class);
    private final ImportFileStorage files = mock(ImportFileStorage.class);
    private final ImportMetrics metrics = mock(ImportMetrics.class);
    private final ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
    private final ImportJobCompletion completion =
            new ImportJobCompletion(jobs, files, Clock.fixed(NOW, ZoneOffset.UTC), metrics, scheduler);
    private final Queue<Runnable> scheduled = new ArrayDeque<>();
    private final List<Long> delays = new ArrayList<>();

    @BeforeEach
    void rejectTheFailureWriteAndCaptureRetries() {
        when(jobs.failIfUnfinished(JOB_ID, NOW, SUMMARY))
                .thenThrow(new DataAccessResourceFailureException("Database unavailable"));
        when(scheduler.schedule(any(Runnable.class), anyLong(), eq(TimeUnit.MILLISECONDS))).thenAnswer(call -> {
            scheduled.add(call.getArgument(0));
            delays.add(call.getArgument(1));
            return null;
        });
    }

    @Test
    void capsBackoffAndStopsWhenTheJobIsAlreadyTerminal() {
        completion.fail(JOB_ID, STAGED, Duration.ZERO, new IOException("Import unreadable"));
        for (int attempt = 0; attempt < 6; attempt++) {
            scheduled.remove().run();
        }

        assertThat(delays).containsExactly(250L, 500L, 1_000L, 2_000L, 4_000L, 5_000L, 5_000L);
        verifyNoInteractions(files);
        doReturn(Optional.empty()).when(jobs).failIfUnfinished(JOB_ID, NOW, SUMMARY);
        scheduled.remove().run();

        assertThat(scheduled).isEmpty();
        verify(files).delete(STAGED);
        verify(metrics).recordDuration(Duration.ZERO);
    }

    @Test
    void stopsRetryingOnShutdownAndLeavesTheFileForStartupRecovery() {
        completion.fail(JOB_ID, STAGED, Duration.ZERO, new IOException("Import unreadable"));
        completion.stop();
        verify(scheduler).shutdownNow();
        when(scheduler.isShutdown()).thenReturn(true);
        scheduled.remove().run();

        verify(jobs).failIfUnfinished(JOB_ID, NOW, SUMMARY);
        assertThat(scheduled).isEmpty();
        verifyNoInteractions(files);
    }
}
