package com.global.ct.frameinventory.frame;

import java.util.List;
import java.util.Set;
import org.springframework.util.MultiValueMap;

record FrameHistoryQuery(FrameChangeSource source, FrameStore.HistoryPosition before, int limit) {

    private static final int DEFAULT_LIMIT = 50;
    static final int MAX_LIMIT = 100;
    private static final Set<String> PARAMETER_NAMES = Set.of("source", "limit", "cursor");

    static FrameHistoryQuery parse(long frameId, String source, Integer limit, MultiValueMap<String, String> params) {
        validateParameterShape(params);
        FrameChangeSource filter = source == null ? null : FrameChangeSource.valueOf(source);
        try {
            var before = FrameHistoryCursor.decode(frameId, filter, params.getFirst("cursor"));
            return new FrameHistoryQuery(filter, before, limit == null ? DEFAULT_LIMIT : limit);
        } catch (FrameHistoryCursor.InvalidCursorException exception) {
            throw new InvalidParameterException("cursor", "Use a nextCursor returned for this frame and source filter.");
        }
    }

    private static void validateParameterShape(MultiValueMap<String, String> params) {
        for (var entry : params.entrySet()) {
            String name = entry.getKey();
            if (!PARAMETER_NAMES.contains(name)) {
                throw new InvalidParameterException("query", "History accepts only source, limit, and cursor.");
            }
            List<String> values = entry.getValue();
            if (values.size() != 1 || values.getFirst().isBlank()) {
                throw new InvalidParameterException(name, "Supply one nonblank " + name + " value.");
            }
        }
        String limit = params.getFirst("limit");
        if (limit != null && !limit.matches("[+-]?[0-9]+")) {
            throw new InvalidParameterException("limit", "The limit must be a decimal integer.");
        }
    }

    static final class InvalidParameterException extends RuntimeException {
        private final String parameter;

        InvalidParameterException(String parameter, String message) {
            super(message);
            this.parameter = parameter;
        }

        String parameter() {
            return parameter;
        }
    }
}
