package com.global.ct.frameinventory.frame.search;

import com.global.ct.frameinventory.frame.DisplayType;
import com.global.ct.frameinventory.frame.FrameEnvironment;
import com.global.ct.frameinventory.frame.FrameStatus;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

public interface SearchPort {

    Page search(Criteria criteria);

    record Criteria(String q, Set<FrameEnvironment> environments, Set<String> regions, Set<FrameStatus> statuses,
                 Set<DisplayType> types, Integer minSchoolDistance, Integer maxSchoolDistance,
                 Sort sort, int limit, String cursor) {

        public static Criteria browse(int limit) {
            return new Criteria(null, Set.of(), Set.of(), Set.of(), Set.of(), null, null, Sort.UPDATED_DESC, limit, null);
        }
    }

    enum Sort { RELEVANCE, UPDATED_ASC, UPDATED_DESC, FRAME_ID_ASC, FRAME_ID_DESC }

    record Page(List<Summary> items, long total, int limit, String nextCursor, Facets facets) {
    }

    record Facets(Map<String, Long> environment, Map<String, Long> region, Map<String, Long> status,
                  Map<String, Long> type) {
    }

    record Summary(long frameId, String description, FrameStatus status, String siteName,
                   String address, String town, String region, String postcode,
                   FrameEnvironment environment, DisplayType type, String formatCode,
                   Integer distanceToClosestSchool, Instant updatedAt, long version) {
    }
}
