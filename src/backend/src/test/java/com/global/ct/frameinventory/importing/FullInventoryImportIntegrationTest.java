package com.global.ct.frameinventory.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.global.ct.frameinventory.MariaDbIntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = {
        "spring.application.name=full-inventory-import-integration-test",
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF",
        "logging.level.org.hibernate.SQL=OFF"
})
@AutoConfigureMockMvc
@Import(FullInventoryImportIntegrationTest.FormatQueryConfiguration.class)
class FullInventoryImportIntegrationTest extends MariaDbIntegrationTest {

    private static final Duration JOB_TIMEOUT = Duration.ofSeconds(120);

    private static FullInventoryCsvFixture fixture;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private FormatQueries formatQueries;

    @BeforeAll
    static void loadCanonicalFixture() throws IOException {
        fixture = FullInventoryCsvFixture.load();
    }

    @BeforeEach
    void emptyMutableInventoryTables() {
        jdbc.update("DELETE FROM search_outbox");
        jdbc.update("DELETE FROM frame_change");
        jdbc.update("DELETE FROM frame");
        jdbc.update("DELETE FROM import_job");
    }

    @Test
    void importsCanonicalInventoryIdempotentlyThenUpdatesOnlyChangedBusinessState() throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        long startingFormatReads = formatQueries.count();
        long startedAt = System.nanoTime();

        SubmittedImport submitted = submit(fixture.canonicalCsv(), "inventory_frame.csv");
        CompletedImport completed = awaitTerminal(submitted);
        long durationMillis = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
        long importSqlStatements = statistics.getPrepareStatementCount() - completed.pollCount();

        System.out.printf(
                "FULL_INVENTORY_IMPORT_METRICS durationMs=%d sqlStatements=%d%n",
                durationMillis,
                importSqlStatements);

        assertThat(completed.report().get("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(formatQueries.count() - startingFormatReads).isEqualTo(1);
        assertCounts(completed.report(), 1_000, 1_000, 0, 0, 0);
        assertThat(completed.report().get("warningCount").asInt()).isZero();
        assertThat(completed.report().get("issues")).isEmpty();
        assertThat(completed.report().get("issuesTruncated").asBoolean()).isFalse();
        assertThat(durationMillis).isPositive();
        assertThat(importSqlStatements).isPositive();

        assertThat(tableCount("frame")).isEqualTo(1_000);
        assertThat(tableCount("frame_change")).isEqualTo(1_000);
        assertThat(tableCount("frame_link")).isEqualTo(2);
        assertLinkedFrames(2_000_100_023L, 2_000_100_024L);
        assertLinkedFrames(2_000_100_025L, 2_000_100_026L);

        Map<Long, Long> versionsAfterFirstImport = frameVersions();
        int changesAfterFirstImport = tableCount("frame_change");
        CompletedImport repeated = awaitTerminal(submit(fixture.canonicalCsv(), "inventory_frame.csv"));

        assertThat(repeated.report().get("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(formatQueries.count() - startingFormatReads).isEqualTo(2);
        assertCounts(repeated.report(), 1_000, 0, 0, 1_000, 0);
        assertThat(frameVersions()).isEqualTo(versionsAfterFirstImport);
        assertThat(tableCount("frame_change")).isEqualTo(changesAfterFirstImport);

        CompletedImport changed = awaitTerminal(submit(
                fixture.withValue("1234604983", "impact_weight", "0.6028"),
                "inventory_frame_changed.csv"));

        assertThat(changed.report().get("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(formatQueries.count() - startingFormatReads).isEqualTo(3);
        assertCounts(changed.report(), 1_000, 0, 1, 999, 0);
        JsonNode changedFrame = getFrame(1_234_604_983L);
        assertThat(changedFrame.at("/commercial/impactWeight").decimalValue())
                .isEqualByComparingTo("0.6028");
        assertThat(changedFrame.get("version").asLong()).isEqualTo(1);
        Map<Long, Long> changedVersions = frameVersions();
        assertThat(changedVersions.get(1_234_604_983L)).isEqualTo(1);
        assertThat(changedVersions.values()).filteredOn(version -> version.equals(1L)).hasSize(1);
        assertThat(tableCount("frame_change")).isEqualTo(1_001);
        assertImpactWeightChange(changed.report().get("id").asLong());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FormatQueryConfiguration {

        @Bean
        FormatQueries formatQueries() {
            return new FormatQueries();
        }

        @Bean
        HibernatePropertiesCustomizer statementInspector(FormatQueries queries) {
            return properties -> properties.put(AvailableSettings.STATEMENT_INSPECTOR, queries);
        }
    }

    private static final class FormatQueries implements StatementInspector {
        private static final Pattern FORMAT_READ = Pattern.compile("\\bfrom\\s+format_definition\\b",
                Pattern.CASE_INSENSITIVE);

        private final AtomicLong reads = new AtomicLong();

        long count() {
            return reads.get();
        }

        @Override
        public String inspect(String statement) {
            if (FORMAT_READ.matcher(statement).find()) {
                reads.incrementAndGet();
            }
            return statement;
        }
    }

    @Test
    void importsEveryOtherFrameWhenOneLatitudeIsInvalid() throws Exception {
        CompletedImport completed = awaitTerminal(submit(
                fixture.withValue("1234604983", "latitude", "91"),
                "inventory_frame_invalid_latitude.csv"));

        assertThat(completed.report().get("status").asText()).isEqualTo("COMPLETED_WITH_ERRORS");
        assertCounts(completed.report(), 1_000, 999, 0, 0, 1);
        assertSingleIssue(
                completed.report(), 2, 1_234_604_983L, "latitude", "OUT_OF_RANGE");
        assertStoredFrameIdsAreCanonicalExcept(1_234_604_983L);
        assertThat(tableCount("frame_change")).isEqualTo(999);
        assertThat(tableCount("frame_link")).isEqualTo(2);
        mvc.perform(get("/api/frames/1234604983"))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsBothOccurrencesOfAFrameIdDuplicatedInsideTheFile() throws Exception {
        CompletedImport completed = awaitTerminal(submit(
                fixture.withDuplicatedFirstRow(),
                "inventory_frame_duplicate.csv"));

        assertThat(completed.report().get("status").asText()).isEqualTo("COMPLETED_WITH_ERRORS");
        assertCounts(completed.report(), 1_001, 999, 0, 0, 2);
        JsonNode issues = completed.report().get("issues");
        assertThat(issues).hasSize(2);
        assertThat(StreamSupport.stream(issues.spliterator(), false)
                .map(issue -> issue.get("line").asLong()))
                .containsExactly(2L, 1_002L);
        StreamSupport.stream(issues.spliterator(), false).forEach(issue -> {
            assertThat(issue.get("frameId").asLong()).isEqualTo(1_234_604_983L);
            assertThat(issue.get("severity").asText()).isEqualTo("ERROR");
            assertThat(issue.get("field").asText()).isEqualTo("frame_id");
            assertThat(issue.get("code").asText()).isEqualTo("DUPLICATE_FRAME_ID");
        });
        assertThat(completed.report().get("issuesTruncated").asBoolean()).isFalse();
        assertStoredFrameIdsAreCanonicalExcept(1_234_604_983L);
        assertThat(tableCount("frame_change")).isEqualTo(999);
        assertThat(tableCount("frame_link")).isEqualTo(2);
    }

    @Test
    void rejectsANewFrameIdAtTheApplicationReservedBoundary() throws Exception {
        CompletedImport completed = awaitTerminal(submit(
                fixture.withValue("1234604983", "frame_id", "3000000000"),
                "inventory_frame_reserved_id.csv"));

        assertThat(completed.report().get("status").asText()).isEqualTo("COMPLETED_WITH_ERRORS");
        assertCounts(completed.report(), 1_000, 999, 0, 0, 1);
        assertSingleIssue(
                completed.report(), 2, 3_000_000_000L, "frame_id", "RESERVED_FRAME_ID");
        assertStoredFrameIdsAreCanonicalExcept(1_234_604_983L);
        assertThat(tableCount("frame_change")).isEqualTo(999);
        assertThat(tableCount("frame_link")).isEqualTo(2);
        mvc.perform(get("/api/frames/3000000000"))
                .andExpect(status().isNotFound());
    }

    private SubmittedImport submit(byte[] csv, String fileName) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", fileName, "text/csv", csv);
        MvcResult accepted = mvc.perform(multipart("/api/imports")
                        .file(file)
                        .header("X-User", "full-inventory-test"))
                .andExpect(status().isAccepted())
                .andReturn();
        JsonNode report = objectMapper.readTree(accepted.getResponse().getContentAsByteArray());
        long jobId = report.get("id").asLong();
        assertThat(accepted.getResponse().getHeader(HttpHeaders.LOCATION))
                .isEqualTo("/api/imports/" + jobId);
        return new SubmittedImport(jobId);
    }

    private CompletedImport awaitTerminal(SubmittedImport submitted) throws Exception {
        long deadline = System.nanoTime() + JOB_TIMEOUT.toNanos();
        int polls = 0;
        while (System.nanoTime() < deadline) {
            MvcResult response = mvc.perform(get("/api/imports/{jobId}", submitted.jobId()))
                    .andExpect(status().isOk())
                    .andReturn();
            polls++;
            JsonNode report = objectMapper.readTree(response.getResponse().getContentAsByteArray());
            String status = report.get("status").asText();
            if (List.of("SUCCEEDED", "COMPLETED_WITH_ERRORS", "FAILED").contains(status)) {
                return new CompletedImport(report, polls);
            }
            Thread.sleep(50);
        }
        return fail("Import Job %s did not finish in %s", submitted.jobId(), JOB_TIMEOUT);
    }

    private void assertLinkedFrames(long firstId, long secondId) throws Exception {
        JsonNode first = getFrame(firstId);
        JsonNode second = getFrame(secondId);
        assertThat(longValues(first.get("linkedFrameIds"))).containsExactly(secondId);
        assertThat(longValues(second.get("linkedFrameIds"))).containsExactly(firstId);
    }

    private JsonNode getFrame(long frameId) throws Exception {
        MvcResult response = mvc.perform(get("/api/frames/{frameId}", frameId))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(response.getResponse().getContentAsByteArray());
    }

    private int tableCount(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private Map<Long, Long> frameVersions() {
        return jdbc.query("SELECT frame_id, version FROM frame ORDER BY frame_id", resultSet -> {
            Map<Long, Long> versions = new LinkedHashMap<>();
            while (resultSet.next()) {
                versions.put(resultSet.getLong("frame_id"), resultSet.getLong("version"));
            }
            return versions;
        });
    }

    private void assertImpactWeightChange(long importJobId) throws IOException {
        Map<String, Object> history = jdbc.queryForMap("""
                SELECT frame_change.change_source, frame_change.import_job_id, frame_change.field_changes
                FROM frame_change
                JOIN frame ON frame.id = frame_change.frame_pk
                WHERE frame.frame_id = 1234604983
                ORDER BY frame_change.changed_at DESC, frame_change.id DESC
                LIMIT 1
                """);
        assertThat(history.get("change_source")).isEqualTo("CSV_IMPORT");
        assertThat(((Number) history.get("import_job_id")).longValue()).isEqualTo(importJobId);
        JsonNode fieldChanges = objectMapper.readTree((String) history.get("field_changes"));
        assertThat(fieldChanges).hasSize(1);
        assertThat(fieldChanges.get(0).get("field").asText()).isEqualTo("commercial.impactWeight");
        assertThat(fieldChanges.get(0).get("before").asText()).isEqualTo("0.6027");
        assertThat(fieldChanges.get(0).get("after").asText()).isEqualTo("0.6028");
    }

    private static List<Long> longValues(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asLong).toList();
    }

    private void assertStoredFrameIdsAreCanonicalExcept(long excludedFrameId) {
        TreeSet<Long> expected = new TreeSet<>(fixture.frameIds());
        expected.remove(excludedFrameId);
        List<Long> actual = jdbc.queryForList(
                "SELECT frame_id FROM frame ORDER BY frame_id", Long.class);
        assertThat(actual).containsExactlyElementsOf(expected);
    }

    private static void assertSingleIssue(
            JsonNode report,
            long line,
            long frameId,
            String field,
            String code) {
        assertThat(report.get("issues")).hasSize(1);
        JsonNode issue = report.get("issues").get(0);
        assertThat(issue.get("line").asLong()).isEqualTo(line);
        assertThat(issue.get("frameId").asLong()).isEqualTo(frameId);
        assertThat(issue.get("severity").asText()).isEqualTo("ERROR");
        assertThat(issue.get("field").asText()).isEqualTo(field);
        assertThat(issue.get("code").asText()).isEqualTo(code);
        assertThat(issue.get("message").asText()).isNotBlank();
        assertThat(report.get("issuesTruncated").asBoolean()).isFalse();
    }

    private static void assertCounts(
            JsonNode report,
            int total,
            int created,
            int updated,
            int unchanged,
            int invalid) {
        assertThat(report.get("totalRows").asInt()).isEqualTo(total);
        assertThat(report.get("createdRows").asInt()).isEqualTo(created);
        assertThat(report.get("updatedRows").asInt()).isEqualTo(updated);
        assertThat(report.get("unchangedRows").asInt()).isEqualTo(unchanged);
        assertThat(report.get("invalidRows").asInt()).isEqualTo(invalid);
    }

    private record SubmittedImport(long jobId) {
    }

    private record CompletedImport(JsonNode report, int pollCount) {
    }
}
