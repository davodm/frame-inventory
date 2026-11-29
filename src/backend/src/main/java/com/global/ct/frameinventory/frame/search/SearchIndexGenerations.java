package com.global.ct.frameinventory.frame.search;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class SearchIndexGenerations {

    // Allow an existing two-minute Point in Time to expire after the alias moves.
    private static final int RETENTION_SECONDS = 130;

    private final JdbcTemplate jdbc;

    SearchIndexGenerations(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void remember(String index) {
        if (index != null) {
            jdbc.update("""
                    INSERT INTO search_index_generation (index_name) VALUES (?)
                    ON DUPLICATE KEY UPDATE retire_after = NULL
                    """, index);
        }
    }

    void retireExcept(String active) {
        jdbc.update("""
                UPDATE search_index_generation
                   SET retire_after = DATE_ADD(UTC_TIMESTAMP(6), INTERVAL ? SECOND)
                 WHERE retire_after IS NULL AND (? IS NULL OR index_name <> ?)
                """, RETENTION_SECONDS, active, active);
    }

    void retire(String candidate) {
        jdbc.update("""
                UPDATE search_index_generation SET retire_after = UTC_TIMESTAMP(6) WHERE index_name = ?
                """, candidate);
    }

    List<String> expired() {
        return jdbc.queryForList("""
                SELECT index_name FROM search_index_generation WHERE retire_after <= UTC_TIMESTAMP(6)
                """, String.class);
    }

    void forget(String index) {
        jdbc.update("DELETE FROM search_index_generation WHERE index_name = ?", index);
    }
}
