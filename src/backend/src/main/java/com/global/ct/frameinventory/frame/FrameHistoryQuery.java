package com.global.ct.frameinventory.frame;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.time.DateTimeException;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import org.springframework.util.MultiValueMap;

record FrameHistoryQuery(FrameChangeSource source, FrameStore.HistoryPosition before, int limit) {

    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 100;
    private static final int MAX_CURSOR_LENGTH = 256;
    private static final Instant EARLIEST_CHANGED_AT = Instant.parse("1000-01-01T00:00:00Z");
    private static final Instant LATEST_CHANGED_AT = Instant.parse("9999-12-31T23:59:59.999999Z");

    static FrameHistoryQuery parse(long frameId, MultiValueMap<String, String> params) {
        FrameChangeSource source = parseSource(singleValue(params, "source"));
        int limit = parseLimit(singleValue(params, "limit"));
        FrameStore.HistoryPosition before = parseCursor(frameId, source, singleValue(params, "cursor"));
        return new FrameHistoryQuery(source, before, limit);
    }

    String cursorAfter(FrameChange change) {
        String value = cursorScope(change.frameId(), source) + change.changedAt() + "|" + change.id();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(UTF_8));
    }

    private static String singleValue(MultiValueMap<String, String> params, String name) {
        List<String> values = params.get(name);
        if (values == null) {
            return null;
        }
        if (values.size() != 1 || values.getFirst().isBlank()) {
            throw new InvalidParameterException("Supply one nonblank " + name + " value.");
        }
        return values.getFirst();
    }

    private static FrameChangeSource parseSource(String value) {
        if (value == null) {
            return null;
        }
        try {
            return FrameChangeSource.valueOf(value);
        } catch (IllegalArgumentException exception) {
            throw new InvalidParameterException("The source must be UI or CSV_IMPORT.");
        }
    }

    private static int parseLimit(String value) {
        if (value == null) {
            return DEFAULT_LIMIT;
        }
        int limit;
        try {
            limit = Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw invalidLimit();
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw invalidLimit();
        }
        return limit;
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

    private static InvalidParameterException invalidLimit() {
        return new InvalidParameterException("The limit must be an integer from 1 through 100.");
    }

    private static InvalidParameterException invalidCursor() {
        return new InvalidParameterException("Use a nextCursor returned for this frame and source filter.");
    }

    static final class InvalidParameterException extends RuntimeException {
        InvalidParameterException(String message) {
            super(message);
        }
    }
}
