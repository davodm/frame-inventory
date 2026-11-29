package com.global.ct.frameinventory.frame.search;

import java.io.IOException;
import java.util.List;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch._types.SortOrder;
import org.springframework.stereotype.Component;

@Component
class OpenSearchFrameSearch implements SearchPort {

    private final OpenSearchClient client;

    OpenSearchFrameSearch(OpenSearchClient client) {
        this.client = client;
    }

    @Override
    public List<Summary> browse(int limit) {
        try {
            var result = client.search(request -> request.index(OpenSearchFrameIndex.ALIAS)
                    .allowPartialSearchResults(false).size(limit)
                    .sort(sort -> sort.field(field -> field.field("updatedAtMicros").order(SortOrder.Desc)))
                    .sort(sort -> sort.field(field -> field.field("frameId").order(SortOrder.Asc))),
                    FrameSearchDocument.class);
            if (result.timedOut() || result.shards().failed().intValue() > 0) {
                throw new SearchUnavailableException();
            }
            return result.hits().hits().stream().map(hit -> hit.source().summary()).toList();
        } catch (IOException | OpenSearchException exception) {
            throw new SearchUnavailableException(exception);
        }
    }
}
