package com.global.ct.frameinventory.importing;

import com.global.ct.frameinventory.common.RequestCorrelationFilter;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

@Component
class ImportTaskQueue {

    private static final int MAX_IN_FLIGHT = 11;

    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(10), threadFactory());
    private int reservations;

    synchronized boolean tryReserve() {
        if (reservations >= MAX_IN_FLIGHT) {
            return false;
        }
        reservations++;
        return true;
    }

    void submitReserved(long jobId, Runnable task) {
        String requestId = MDC.get(RequestCorrelationFilter.MDC_KEY);
        try {
            executor.execute(() -> {
                try {
                    MDC.put("importJobId", Long.toString(jobId));
                    if (requestId != null) {
                        MDC.put(RequestCorrelationFilter.MDC_KEY, requestId);
                    }
                    task.run();
                } finally {
                    MDC.remove("importJobId");
                    MDC.remove(RequestCorrelationFilter.MDC_KEY);
                    release();
                }
            });
        } catch (RuntimeException exception) {
            release();
            throw exception;
        }
    }

    synchronized void release() {
        if (reservations > 0) {
            reservations--;
        }
    }

    @PreDestroy
    void close() {
        executor.shutdownNow();
    }

    private static ThreadFactory threadFactory() {
        AtomicInteger sequence = new AtomicInteger();
        return task -> {
            Thread thread = new Thread(task, "frame-import-" + sequence.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }
}
