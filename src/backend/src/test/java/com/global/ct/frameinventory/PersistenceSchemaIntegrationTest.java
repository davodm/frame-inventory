package com.global.ct.frameinventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class PersistenceSchemaIntegrationTest extends MariaDbIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void flywayCreatesThePersistenceTables() {
        List<String> tables = jdbcTemplate.queryForList(
                """
                SELECT table_name
                FROM information_schema.tables
                WHERE table_schema = DATABASE()
                """,
                String.class);

        assertThat(tables).contains(
                "frame",
                "frame_location",
                "frame_format",
                "format_definition",
                "frame_commercial",
                "frame_external_reference",
                "frame_link",
                "import_job",
                "frame_change");
    }

    @Test
    void flywaySeedsTheKnownFormatDefinitions() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM format_definition",
                Integer.class);

        assertThat(count).isEqualTo(9);
    }
}
