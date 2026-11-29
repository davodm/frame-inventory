package com.global.ct.frameinventory.frame.search;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.search.worker-enabled", havingValue = "true", matchIfMissing = true)
class FrameSearchWorker {

    private static final Logger LOG = LoggerFactory.getLogger(FrameSearchWorker.class);

    private final FrameIndexRebuilder rebuilder;
    private final OpenSearchFrameIndex index;
    private final SearchIndexGenerations generations;
    private final FrameOutboxIndexer indexer;
    private final SearchOutbox outbox;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("frame-search-worker").daemon().factory());
    private FrameIndexRebuilder.Build candidate;
    private boolean rebuilt;
    private boolean initialized;
    private int consecutiveFailures;
    private long retryAfter = System.nanoTime();
    private long rebuildAfter = retryAfter;
    private long cleanupAfter = retryAfter;

    FrameSearchWorker(FrameIndexRebuilder rebuilder, OpenSearchFrameIndex index, SearchIndexGenerations generations,
                      FrameOutboxIndexer indexer, SearchOutbox outbox) {
        this.rebuilder = rebuilder;
        this.index = index;
        this.generations = generations;
        this.indexer = indexer;
        this.outbox = outbox;
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        executor.scheduleWithFixedDelay(this::run, 0, 500, TimeUnit.MILLISECONDS);
    }

    private void run() {
        if (System.nanoTime() - retryAfter < 0) {
            return;
        }
        try {
            advance();
            consecutiveFailures = 0;
        } catch (IOException | RuntimeException exception) {
            int delaySeconds = 1 << Math.min(consecutiveFailures, 5);
            consecutiveFailures = Math.min(consecutiveFailures + 1, 5);
            retryAfter = System.nanoTime() + TimeUnit.SECONDS.toNanos(delaySeconds);
            LOG.warn("Frame search worker will retry in {} seconds after {}", delaySeconds,
                    exception.getClass().getSimpleName());
        }
    }

    private void advance() throws IOException {
        String active = index.activeIndex();
        if (!initialized) {
            generations.remember(active);
            generations.retireExcept(active);
            initialized = true;
        }
        if (candidate != null && candidate.name.equals(active)) {
            finish(active);
        }
        if (active == null) {
            rebuilt = false;
        }
        if (!rebuilt && candidate == null && System.nanoTime() - rebuildAfter >= 0) {
            begin();
        }
        if (!indexer.deliver(active, candidate == null ? null : candidate.name)) {
            rejectCandidate();
        }
        if (candidate != null) {
            advanceCandidate();
        }
        if (System.nanoTime() - cleanupAfter >= 0) {
            for (String expired : generations.expired()) {
                if (!expired.equals(active) && (candidate == null || !expired.equals(candidate.name))) {
                    index.delete(expired);
                    generations.forget(expired);
                }
            }
            cleanupAfter = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        }
    }

    private void begin() {
        try {
            candidate = rebuilder.begin();
        } catch (IOException | OpenSearchException exception) {
            retryRebuild();
        }
    }

    private void advanceCandidate() throws IOException {
        try {
            if (!candidate.scanComplete) {
                rebuilder.backfill(candidate);
            }
            if (!candidate.scanComplete || outbox.hasPending()) {
                return;
            }
            rebuilder.verify(candidate);
        } catch (IOException | OpenSearchException exception) {
            rejectCandidate();
            return;
        }
        // If the response is lost, the next pass checks the alias before proceeding.
        index.publish(candidate.name);
        finish(candidate.name);
    }

    private void finish(String active) {
        generations.retireExcept(active);
        candidate = null;
        rebuilt = true;
    }

    private void rejectCandidate() {
        generations.retire(candidate.name);
        candidate = null;
        retryRebuild();
    }

    private void retryRebuild() {
        rebuildAfter = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        LOG.warn("Frame search candidate failed and will be rebuilt");
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
