package com.global.ct.frameinventory.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class ImportTaskQueueTest {

    @Test
    void runsOneTaskAtATimeAndBoundsThePendingQueueAtTen() throws InterruptedException {
        ImportTaskQueue queue = new ImportTaskQueue();
        CountDownLatch running = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(11);
        try {
            assertThat(queue.tryReserve()).isTrue();
            queue.submitReserved(() -> {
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
                queue.submitReserved(finished::countDown);
            }
            assertThat(queue.tryReserve()).isFalse();

            release.countDown();
            assertThat(finished.await(2, TimeUnit.SECONDS)).isTrue();
        } finally {
            release.countDown();
            queue.close();
        }
    }
}
