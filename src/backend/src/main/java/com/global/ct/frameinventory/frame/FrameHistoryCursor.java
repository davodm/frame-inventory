package com.global.ct.frameinventory.frame;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.time.DateTimeException;
import java.time.Instant;
import java.util.Base64;

final class FrameHistoryCursor {

    private static final int MAX_CURSOR_LENGTH = 256;
    private static final Instant EARLIEST_CHANGED_AT = Instant.parse("1000-01-01T00:00:00Z");
    private static final Instant LATEST_CHANGED_AT = Instant.parse("9999-12-31T23:59:59.999999Z");

    private FrameHistoryCursor() {
    }

    static String encode(FrameChangeSource source, FrameChange change) {
        String value = scope(change.frameId(), source) + change.changedAt() + "|" + change.id();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(UTF_8));
    }

    static FrameStore.HistoryPosition decode(long frameId, FrameChangeSource source, String cursor) {
        if (cursor == null) {
            return null;
        }
        if (cursor.length() > MAX_CURSOR_LENGTH) {
            throw new InvalidCursorException();
        }
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(cursor), UTF_8);
            String scope = scope(frameId, source);
            if (!decoded.startsWith(scope)) {
                throw new InvalidCursorException();
            }
            String[] position = decoded.substring(scope.length()).split("\\|", -1);
            if (position.length != 2) {
                throw new InvalidCursorException();
            }
            Instant changedAt = Instant.parse(position[0]);
            long id = Long.parseLong(position[1]);
            if (id <= 0 || changedAt.getNano() % 1_000 != 0
                    || changedAt.isBefore(EARLIEST_CHANGED_AT) || changedAt.isAfter(LATEST_CHANGED_AT)) {
                throw new InvalidCursorException();
            }
            return new FrameStore.HistoryPosition(changedAt, id);
        } catch (DateTimeException | IllegalArgumentException exception) {
            throw new InvalidCursorException();
        }
    }

    private static String scope(long frameId, FrameChangeSource source) {
        return "1|" + frameId + "|" + (source == null ? "ALL" : source.name()) + "|";
    }

    static final class InvalidCursorException extends RuntimeException {
    }
}
