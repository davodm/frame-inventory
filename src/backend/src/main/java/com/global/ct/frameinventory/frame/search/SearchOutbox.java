package com.global.ct.frameinventory.frame.search;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class SearchOutbox {

    private final JdbcTemplate jdbc;

    SearchOutbox(JdbcTemplate jdbc, MeterRegistry metrics) {
        this.jdbc = jdbc;
        Gauge.builder("frame.search.outbox.pending", this,
                        outbox -> outbox.count("failed_at IS NULL"))
                .register(metrics);
        Gauge.builder("frame.search.outbox.failed", this,
                        outbox -> outbox.count("failed_at IS NOT NULL"))
                .register(metrics);
        Gauge.builder("frame.search.outbox.oldest.pending.seconds", this, SearchOutbox::oldestPendingSeconds)
                .register(metrics);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(List<FrameVersion> frames) {
        jdbc.batchUpdate("""
                INSERT INTO search_outbox (frame_id, frame_version, created_at, next_attempt_at)
                VALUES (?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, frames.stream().map(frame -> new Object[]{frame.frameId(), frame.version()}).toList());
    }

    List<Entry> ready(int limit) {
        return jdbc.query("""
                SELECT id, frame_id, frame_version, attempts FROM search_outbox
                WHERE failed_at IS NULL AND next_attempt_at <= UTC_TIMESTAMP(6)
                ORDER BY next_attempt_at, id LIMIT ?
                """, (row, ignored) -> new Entry(row.getLong("id"), row.getLong("frame_id"),
                row.getLong("frame_version"), row.getInt("attempts")), limit);
    }

    boolean hasPending() {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM search_outbox WHERE failed_at IS NULL)", Boolean.class));
    }

    void acknowledge(List<Long> ids) {
        jdbc.batchUpdate("DELETE FROM search_outbox WHERE id = ?",
                ids.stream().map(id -> new Object[]{id}).toList());
    }

    void retry(Entry entry, String error) {
        int delaySeconds = 1 << Math.min(entry.attempts(), 6);
        jdbc.update("""
                UPDATE search_outbox SET attempts = LEAST(attempts + 1, 6), last_error = ?,
                  next_attempt_at = DATE_ADD(UTC_TIMESTAMP(6), INTERVAL ? SECOND) WHERE id = ?
                """, error, delaySeconds, entry.id());
    }

    void fail(Entry entry, String error) {
        jdbc.update("UPDATE search_outbox SET failed_at = UTC_TIMESTAMP(6), last_error = ? WHERE id = ?",
                error, entry.id());
    }

    private long count(String predicate) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM search_outbox WHERE " + predicate, Long.class);
    }

    private long oldestPendingSeconds() {
        return jdbc.queryForObject("""
                SELECT COALESCE(TIMESTAMPDIFF(SECOND, MIN(created_at), UTC_TIMESTAMP(6)), 0)
                  FROM search_outbox WHERE failed_at IS NULL
                """, Long.class);
    }

    public record FrameVersion(long frameId, long version) {
    }

    record Entry(long id, long frameId, long version, int attempts) {
    }
}
