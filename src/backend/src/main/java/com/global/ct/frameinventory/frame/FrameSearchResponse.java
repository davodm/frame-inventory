package com.global.ct.frameinventory.frame;

import com.global.ct.frameinventory.frame.search.SearchPort;
import java.time.Instant;
import java.util.List;
import java.util.Map;

record FrameSearchResponse(List<Item> items, long total, int limit, String nextCursor, Facets facets) {

    static FrameSearchResponse from(SearchPort.Page page) {
        var facets = page.facets();
        return new FrameSearchResponse(page.items().stream().map(Item::from).toList(),
                page.total(), page.limit(), page.nextCursor(),
                new Facets(facets.environment(), facets.region(), facets.status(), facets.type()));
    }

    record Item(long frameId, String description, FrameStatus status, String siteName, String address, String town,
                String region, String postcode, FrameEnvironment environment, DisplayType type, String formatCode,
                Integer distanceToClosestSchool, Instant updatedAt, long version) {

        static Item from(SearchPort.Summary frame) {
            return new Item(frame.frameId(), frame.description(), frame.status(), frame.siteName(), frame.address(),
                    frame.town(), frame.region(), frame.postcode(), frame.environment(), frame.type(), frame.formatCode(),
                    frame.distanceToClosestSchool(), frame.updatedAt(), frame.version());
        }
    }

    record Facets(Map<String, Long> environment, Map<String, Long> region, Map<String, Long> status,
                  Map<String, Long> type) {
    }
}
