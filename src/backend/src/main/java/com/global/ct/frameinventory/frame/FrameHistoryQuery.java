package com.global.ct.frameinventory.frame;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.time.DateTimeException;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import org.springframework.util.MultiValueMap;

record FrameHistoryQuery(FrameChangeSource source, FrameStore.HistoryPosition before, int limit) {

    private static final int DEFAULT_LIMIT = 50;
    static final int MAX_LIMIT = 100;
    private static final Set<String> PARAMETER_NAMES = Set.of("source", "limit", "cursor");
    private static final int MAX_CURSOR_LENGTH = 256;
    private static final Instant EARLIEST_CHANGED_AT = Instant.parse("1000-01-01T00:00:00Z");
    private static final Instant LATEST_CHANGED_AT = Instant.parse("9999-12-31T23:59:59.999999Z");

    static FrameHistoryQuery parse(long frameId, String source, Integer limit, MultiValueMap<String, String> params) {
        validateParameterShape(params);
        FrameChangeSource filter = source == null ? null : FrameChangeSource.valueOf(source);
        FrameStore.HistoryPosition before = parseCursor(frameId, filter, params.getFirst("cursor"));
        return new FrameHistoryQuery(filter, before, limit == null ? DEFAULT_LIMIT : limit);
    }

    String cursorAfter(FrameChange change) {
        String value = cursorScope(change.frameId(), source) + change.changedAt() + "|" + change.id();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(UTF_8));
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

    private static FrameStore.HistoryPosition parseCursor(long frameId, FrameChangeSource source, String cursor) {
        if (cursor == null) {
            return null;
        }
        if (cursor.length() > MAX_CURSOR_LENGTH) {
            throw invalidCursor();
        }
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(cursor), UTF_8);
            String scope = cursorScope(frameId, source);
            if (!decoded.startsWith(scope)) {
                throw invalidCursor();
            }
            String[] position = decoded.substring(scope.length()).split("\\|", -1);
            if (position.length != 2) {
                throw invalidCursor();
            }
            Instant changedAt = Instant.parse(position[0]);
            long id = Long.parseLong(position[1]);
            if (id <= 0 || changedAt.getNano() % 1_000 != 0
                    || changedAt.isBefore(EARLIEST_CHANGED_AT) || changedAt.isAfter(LATEST_CHANGED_AT)) {
                throw invalidCursor();
            }
            return new FrameStore.HistoryPosition(changedAt, id);
        } catch (DateTimeException | IllegalArgumentException exception) {
            throw invalidCursor();
        }
    }

    private static String cursorScope(long frameId, FrameChangeSource source) {
        return "1|" + frameId + "|" + (source == null ? "ALL" : source.name()) + "|";
    }

    private static InvalidParameterException invalidCursor() {
        return new InvalidParameterException("cursor", "Use a nextCursor returned for this frame and source filter.");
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
