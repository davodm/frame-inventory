package com.global.ct.frameinventory.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class ImportTaskQueueTest {

    @Test
    void runsOneTaskAtATimeAndBoundsThePendingQueueAtTen() throws InterruptedException {
        ImportTaskQueue queue = new ImportTaskQueue();
        CountDownLatch running = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(11);
        try {
            assertThat(queue.tryReserve()).isTrue();
            queue.submitReserved(1, () -> {
                running.countDown();
                try {
                    release.await();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } finally {
                    finished.countDown();
                }
            });
            assertThat(running.await(2, TimeUnit.SECONDS)).isTrue();

            for (int index = 0; index < 10; index++) {
                assertThat(queue.tryReserve()).isTrue();
                queue.submitReserved(index + 2, finished::countDown);
            }
            assertThat(queue.tryReserve()).isFalse();

            release.countDown();
            assertThat(finished.await(2, TimeUnit.SECONDS)).isTrue();
        } finally {
            release.countDown();
            queue.close();
        }
    }

    @Test
    void givesEachWorkerTaskItsOwnJobAndSubmissionRequestIds() throws Exception {
        ImportTaskQueue queue = new ImportTaskQueue();
        var first = new CompletableFuture<Map<String, String>>();
        var second = new CompletableFuture<Map<String, String>>();
        try {
            try (var ignored = MDC.putCloseable("requestId", "upload-request")) {
                assertThat(queue.tryReserve()).isTrue();
                queue.submitReserved(42, () -> first.complete(MDC.getCopyOfContextMap()));
            }
            assertThat(queue.tryReserve()).isTrue();
            queue.submitReserved(43, () -> second.complete(MDC.getCopyOfContextMap()));

            assertThat(first.get(2, TimeUnit.SECONDS))
                    .containsEntry("requestId", "upload-request").containsEntry("importJobId", "42");
            assertThat(second.get(2, TimeUnit.SECONDS))
                    .doesNotContainKey("requestId").containsEntry("importJobId", "43");
        } finally {
            queue.close();
        }
    }
}
