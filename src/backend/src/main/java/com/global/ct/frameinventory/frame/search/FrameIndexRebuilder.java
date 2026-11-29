package com.global.ct.frameinventory.frame.search;

import com.global.ct.frameinventory.frame.FrameStore;
import java.io.IOException;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
class FrameIndexRebuilder {

    private static final int BATCH_SIZE = 250;

    private final FrameStore frames;
    private final OpenSearchFrameIndex index;

    FrameIndexRebuilder(FrameStore frames, OpenSearchFrameIndex index) {
        this.frames = frames;
        this.index = index;
    }

    void rebuild() throws IOException {
        String candidate = index.create();
        long after = 0;
        long scanned = 0;
        FrameSearchDocument sample = null;
        List<FrameSearchDocument> batch = readAfter(after);
        while (!batch.isEmpty()) {
            write(candidate, batch);
            scanned += batch.size();
            sample = batch.getLast();
            after = sample.frameId();
            batch = readAfter(after);
        }
        index.verify(candidate, scanned, sample);
        index.publish(candidate);
    }

    private List<FrameSearchDocument> readAfter(long after) {
        return frames.findBatchAfter(after, BATCH_SIZE).stream().map(FrameSearchDocument::from).toList();
    }

    private void write(String candidate, List<FrameSearchDocument> documents) throws IOException {
        if (index.write(candidate, documents).stream().anyMatch(item -> !OpenSearchFrameIndex.applied(item))) {
            throw new IOException("OpenSearch rejected a frame backfill document");
        }
    }
}
