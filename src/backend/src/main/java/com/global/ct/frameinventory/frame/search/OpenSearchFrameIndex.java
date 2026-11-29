package com.global.ct.frameinventory.frame.search;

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

    void verify(String candidate, long scanned, FrameSearchDocument sample) throws IOException {
        var refresh = client.indices().refresh(request -> request.index(candidate));
        var count = client.count(request -> request.index(candidate));
        if (refresh.shards().failed().intValue() > 0 || count.shards().failed().intValue() > 0
                || count.count() < scanned) {
            throw new IOException("The candidate frame index failed verification");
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
}
