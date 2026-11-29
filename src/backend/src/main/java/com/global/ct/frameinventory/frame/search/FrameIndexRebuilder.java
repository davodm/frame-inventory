package com.global.ct.frameinventory.frame.search;

import com.global.ct.frameinventory.frame.FrameStore;
import java.io.IOException;
import java.util.List;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.springframework.stereotype.Component;

@Component
class FrameIndexRebuilder {

    private static final int BATCH_SIZE = 250;

    private final FrameStore frames;
    private final OpenSearchFrameIndex index;
    private final SearchIndexGenerations generations;

    FrameIndexRebuilder(FrameStore frames, OpenSearchFrameIndex index, SearchIndexGenerations generations) {
        this.frames = frames;
        this.index = index;
        this.generations = generations;
    }

    Build begin() throws IOException {
        String candidate = index.newIndexName();
        generations.remember(candidate);
        try {
            index.create(candidate);
        } catch (IOException | OpenSearchException exception) {
            generations.retire(candidate);
            throw exception;
        }
        return new Build(candidate);
    }

    void backfill(Build build) throws IOException {
        List<FrameSearchDocument> documents = frames.findBatchAfter(build.after, BATCH_SIZE).stream()
                .map(FrameSearchDocument::from).toList();
        if (documents.isEmpty()) {
            build.scanComplete = true;
            return;
        }
        if (index.write(build.name, documents).stream().anyMatch(item -> !OpenSearchFrameIndex.applied(item))) {
            throw new IOException("OpenSearch rejected a frame backfill document");
        }
        build.sample = documents.getLast();
        build.after = build.sample.frameId();
        build.scanned += documents.size();
    }

    void verify(Build build) throws IOException {
        index.verify(build.name, build.scanned, build.sample);
    }

    static final class Build {
        final String name;
        private long after;
        private long scanned;
        private FrameSearchDocument sample;
        boolean scanComplete;

        Build(String name) {
            this.name = name;
        }
    }
}
