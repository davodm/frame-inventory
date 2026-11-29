package com.global.ct.frameinventory.frame.search;

import com.global.ct.frameinventory.frame.FrameVersion;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch._types.VersionType;
import org.opensearch.client.opensearch._types.mapping.TypeMapping;
import org.opensearch.client.opensearch.core.bulk.BulkResponseItem;
import org.opensearch.client.opensearch.indices.update_aliases.Action;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
class OpenSearchFrameIndex {

    static final String ALIAS = "frames-search";
    private static final String PREFIX = "frame-inventory-frames-v1-";
    private static final int VERIFICATION_BATCH_SIZE = 250;

    private final OpenSearchClient client;
    private final TypeMapping mapping;

    OpenSearchFrameIndex(OpenSearchClient client) throws IOException {
        this.client = client;
        var mapper = client._transport().jsonpMapper();
        try (var input = new ClassPathResource("search/frames-v1.mapping.json").getInputStream();
             var parser = mapper.jsonProvider().createParser(input)) {
            mapping = TypeMapping._DESERIALIZER.deserialize(parser, mapper);
        }
    }

    String activeIndex() throws IOException {
        try {
            var indices = client.indices().getAlias(request -> request.name(ALIAS)).result().keySet();
            if (indices.size() != 1) {
                throw new IOException("The frame search alias must target one index");
            }
            return indices.iterator().next();
        } catch (OpenSearchException exception) {
            if (exception.status() == 404) {
                return null;
            }
            throw exception;
        }
    }

    String newIndexName() {
        return PREFIX + UUID.randomUUID();
    }

    void create(String index) throws IOException {
        var result = client.indices().create(request -> request.index(index).mappings(mapping)
                .settings(settings -> settings.numberOfShards("1").numberOfReplicas("0")
                        .refreshInterval(time -> time.time("1s"))));
        if (!result.acknowledged() || !result.shardsAcknowledged()) {
            throw new IOException("OpenSearch did not confirm creation of the frame index");
        }
    }

    void delete(String index) throws IOException {
        try {
            if (!client.indices().delete(request -> request.index(index)).acknowledged()) {
                throw new IOException("OpenSearch did not confirm deletion of the retired frame index");
            }
        } catch (OpenSearchException exception) {
            if (exception.status() != 404) {
                throw exception;
            }
        }
    }

    List<BulkResponseItem> write(String index, List<FrameSearchDocument> documents) throws IOException {
        var response = client.bulk(request -> {
            for (FrameSearchDocument document : documents) {
                request.operations(operation -> operation.index(item -> item.index(index)
                        .id(document.frameIdKeyword()).version(Math.addExact(document.version(), 1))
                        .versionType(VersionType.External).document(document)));
            }
            return request;
        });
        return response.items();
    }

    static boolean applied(BulkResponseItem item) {
        return item.error() == null || (item.status() == 409
                && "version_conflict_engine_exception".equals(item.error().type()));
    }

    void verify(String candidate, List<FrameVersion> expected, FrameSearchDocument sample) throws IOException {
        var refresh = client.indices().refresh(request -> request.index(candidate));
        var count = client.count(request -> request.index(candidate));
        if (refresh.shards().failed().intValue() > 0 || count.shards().failed().intValue() > 0
                || count.count() != expected.size()) {
            throw new IOException("The candidate frame index failed verification");
        }
        for (int start = 0; start < expected.size(); start += VERIFICATION_BATCH_SIZE) {
            int end = Math.min(start + VERIFICATION_BATCH_SIZE, expected.size());
            verifyVersions(candidate, expected.subList(start, end));
        }
        if (sample != null) {
            var actual = client.get(request -> request.index(candidate).id(sample.frameIdKeyword()),
                    FrameSearchDocument.class).source();
            if (actual == null || actual.version() < sample.version()
                    || (actual.version() == sample.version() && !actual.equals(sample))) {
                throw new IOException("The candidate frame document failed verification");
            }
        }
    }

    private void verifyVersions(String candidate, List<FrameVersion> expected) throws IOException {
        List<String> ids = expected.stream().map(frame -> Long.toString(frame.frameId())).toList();
        var documents = client.mget(request -> request.index(candidate).ids(ids).realtime(false)
                        .sourceIncludes("frameId", "frameIdKeyword", "version"), IndexedFrameVersion.class)
                .docs();
        if (documents.size() != expected.size()) {
            throw new IOException("The candidate frame index returned an incomplete verification batch");
        }
        for (int position = 0; position < documents.size(); position++) {
            var item = documents.get(position);
            var frame = expected.get(position);
            String id = ids.get(position);
            var actual = item.isResult() ? item.result() : null;
            var expectedSource = new IndexedFrameVersion(frame.frameId(), id, frame.version());
            if (actual == null || !actual.found() || !id.equals(actual.id())
                    || !expectedSource.equals(actual.source())) {
                throw new IOException("A candidate frame ID or version did not match MariaDB");
            }
        }
    }

    void publish(String candidate) throws IOException {
        String active = activeIndex();
        if (candidate.equals(active)) {
            return;
        }
        List<Action> actions = new ArrayList<>();
        if (active != null) {
            actions.add(Action.of(action -> action.remove(remove -> remove.index(active).alias(ALIAS).mustExist(true))));
        }
        actions.add(Action.of(action -> action.add(add -> add.index(candidate).alias(ALIAS))));
        if (!client.indices().updateAliases(request -> request.actions(actions)).acknowledged()) {
            throw new IOException("OpenSearch did not confirm the frame search alias update");
        }
    }

    private record IndexedFrameVersion(Long frameId, String frameIdKeyword, Long version) {
    }
}
