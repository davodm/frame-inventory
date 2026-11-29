package com.global.ct.frameinventory.frame.search;

import com.global.ct.frameinventory.frame.FrameStore;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch.core.bulk.BulkResponseItem;
import org.springframework.stereotype.Component;

@Component
class FrameOutboxIndexer {

    private static final int BATCH_SIZE = 250;

    private final SearchOutbox outbox;
    private final FrameStore frames;
    private final OpenSearchFrameIndex index;

    FrameOutboxIndexer(SearchOutbox outbox, FrameStore frames, OpenSearchFrameIndex index) {
        this.outbox = outbox;
        this.frames = frames;
        this.index = index;
    }

    boolean deliver(String active, String candidate) throws IOException {
        if (active == null && candidate == null) {
            return true;
        }
        var entries = outbox.ready(BATCH_SIZE);
        if (entries.isEmpty()) {
            return true;
        }
        var ids = entries.stream().map(SearchOutbox.Entry::frameId).distinct().toList();
        Map<Long, FrameSearchDocument> current = new LinkedHashMap<>();
        frames.findByFrameIds(ids).stream().map(FrameSearchDocument::from)
                .forEach(document -> current.put(document.frameId(), document));
        for (var entry : entries) {
            if (!current.containsKey(entry.frameId())) {
                outbox.fail(entry, "FRAME_MISSING");
            } else if (current.get(entry.frameId()).version() < entry.version()) {
                throw new IOException("The committed frame version was below the outbox version");
            }
        }
        if (current.isEmpty()) {
            return true;
        }

        var documents = List.copyOf(current.values());
        boolean candidateAccepted = candidate == null || writeCandidate(candidate, documents);
        if (active == null) {
            if (candidateAccepted) {
                outbox.acknowledge(entries.stream().filter(entry -> current.containsKey(entry.frameId()))
                        .map(SearchOutbox.Entry::id).toList());
            }
            return candidateAccepted;
        }

        // A failed candidate is discarded by the worker. The active index can still make progress.
        recordDelivery(entries, index.write(active, documents));
        return candidateAccepted;
    }

    private boolean writeCandidate(String candidate, List<FrameSearchDocument> documents) {
        try {
            return index.write(candidate, documents).stream().allMatch(OpenSearchFrameIndex::applied);
        } catch (IOException | OpenSearchException exception) {
            return false;
        }
    }

    private void recordDelivery(List<SearchOutbox.Entry> entries, List<BulkResponseItem> items) {
        Map<String, BulkResponseItem> results = new LinkedHashMap<>();
        items.forEach(item -> results.put(item.id(), item));
        List<Long> acknowledged = new ArrayList<>();
        for (var entry : entries) {
            BulkResponseItem item = results.get(Long.toString(entry.frameId()));
            if (item == null) {
                continue;
            }
            if (OpenSearchFrameIndex.applied(item)) {
                acknowledged.add(entry.id());
            } else if (item.status() == 408 || item.status() == 429 || item.status() >= 500) {
                outbox.retry(entry, "BULK_" + item.status());
            } else {
                outbox.fail(entry, "BULK_" + item.status());
            }
        }
        outbox.acknowledge(acknowledged);
    }
}
