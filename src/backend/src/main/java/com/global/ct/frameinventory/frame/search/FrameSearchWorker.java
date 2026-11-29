package com.global.ct.frameinventory.frame.search;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.search.worker-enabled", havingValue = "true", matchIfMissing = true)
class FrameSearchWorker {

    private static final Logger LOG = LoggerFactory.getLogger(FrameSearchWorker.class);

    private final FrameIndexRebuilder rebuilder;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("frame-search-worker").daemon().factory());
    private boolean rebuilt;

    FrameSearchWorker(FrameIndexRebuilder rebuilder) {
        this.rebuilder = rebuilder;
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        executor.scheduleWithFixedDelay(this::run, 0, 2, TimeUnit.SECONDS);
    }

    private void run() {
        if (!rebuilt) {
            try {
                rebuilder.rebuild();
                rebuilt = true;
            } catch (IOException | RuntimeException exception) {
                LOG.warn("Frame search rebuild will retry after {}", exception.getClass().getSimpleName());
            }
        }
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
