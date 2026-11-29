package com.global.ct.frameinventory.frame;

import com.global.ct.frameinventory.frame.search.InvalidSearchParameter;
import com.global.ct.frameinventory.frame.search.SearchPort;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.util.MultiValueMap;

final class FrameSearchParameters {

    static final int MAX_QUERY_LENGTH = 200;
    static final int MAX_LIMIT = 100;
    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_QUERY_TERMS = 16;
    private static final Set<String> MULTI_VALUE = Set.of("environment", "region", "status", "type");
    private static final Set<String> SINGLE_VALUE = Set.of("q", "limit", "sort", "cursor",
            "minSchoolDistance", "maxSchoolDistance");

    private FrameSearchParameters() {
    }

    static SearchPort.Criteria parse(String q, Integer limit, Integer minSchoolDistance, Integer maxSchoolDistance,
                                  MultiValueMap<String, String> params) {
        for (var parameter : params.entrySet()) {
            String name = parameter.getKey();
            if (!SINGLE_VALUE.contains(name) && !MULTI_VALUE.contains(name)) {
                throw new InvalidSearchParameter(name, "This search parameter is unsupported.");
            }
            if (SINGLE_VALUE.contains(name) && parameter.getValue().size() != 1) {
                throw new InvalidSearchParameter(name, "Supply this parameter once.");
            }
        }
        for (String name : List.of("limit", "minSchoolDistance", "maxSchoolDistance")) {
            if (params.containsKey(name) && params.getFirst(name).isBlank()) {
                throw new InvalidSearchParameter(name, "Supply an integer for this parameter.");
            }
        }
        if (minSchoolDistance != null && maxSchoolDistance != null && minSchoolDistance > maxSchoolDistance) {
            throw new InvalidSearchParameter("maxSchoolDistance", "The maximum must be at least the minimum.");
        }
        String text = q == null || q.isBlank() ? null : q.strip();
        if (text != null && text.split("[^\\p{L}\\p{N}]+").length > MAX_QUERY_TERMS) {
            throw new InvalidSearchParameter("q", "Supply at most " + MAX_QUERY_TERMS + " search terms.");
        }
        return new SearchPort.Criteria(text, enums(params, "environment", FrameEnvironment.class), regions(params),
                enums(params, "status", FrameStatus.class), enums(params, "type", DisplayType.class),
                minSchoolDistance, maxSchoolDistance, sort(params.getFirst("sort"), text),
                limit == null ? DEFAULT_LIMIT : limit, params.getFirst("cursor"));
    }

    private static SearchPort.Sort sort(String sort, String q) {
        if (sort == null) {
            return q == null ? SearchPort.Sort.UPDATED_DESC : SearchPort.Sort.RELEVANCE;
        }
        return switch (sort) {
            case "updatedAt:asc" -> SearchPort.Sort.UPDATED_ASC;
            case "updatedAt:desc" -> SearchPort.Sort.UPDATED_DESC;
            case "frameId:asc" -> SearchPort.Sort.FRAME_ID_ASC;
            case "frameId:desc" -> SearchPort.Sort.FRAME_ID_DESC;
            default -> throw new InvalidSearchParameter("sort", "Sort by updatedAt or frameId in either direction.");
        };
    }

    private static <E extends Enum<E>> Set<E> enums(MultiValueMap<String, String> params, String name, Class<E> type) {
        Set<E> values = new TreeSet<>();
        for (String value : params.getOrDefault(name, List.of())) {
            try {
                values.add(Enum.valueOf(type, value));
            } catch (IllegalArgumentException exception) {
                throw new InvalidSearchParameter(name, "Supply a valid " + name + " value.");
            }
        }
        return values;
    }

    private static Set<String> regions(MultiValueMap<String, String> params) {
        Set<String> values = new TreeSet<>();
        for (String value : params.getOrDefault("region", List.of())) {
            if (value.isBlank() || value.length() > FrameWriteInput.Location.MAX_REGION_LENGTH) {
                throw new InvalidSearchParameter("region", "Supply a nonblank region of at most "
                        + FrameWriteInput.Location.MAX_REGION_LENGTH + " characters.");
            }
            values.add(value);
        }
        return values;
    }
}
