package com.global.ct.frameinventory.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.global.ct.frameinventory.MariaDbIntegrationTest;
import com.global.ct.frameinventory.frame.FrameChangeSource;
import com.global.ct.frameinventory.frame.FrameStore;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class ImportApiIntegrationTest extends MariaDbIntegrationTest {

    private static final long FIRST_VALID_ID = 2_200_001_001L;
    private static final long SECOND_VALID_ID = 2_200_001_002L;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ImportJobStore jobs;

    @Autowired
    private FrameStore frames;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MeterRegistry metrics;

    @Test
    void acceptsProcessesAndReportsARealCsvThenLeavesAnIdenticalReimportUnchanged() throws Exception {
        var createdRows = metrics.get("frame.import.rows").tag("outcome", "created").counter();
        var unchangedRows = metrics.get("frame.import.rows").tag("outcome", "unchanged").counter();
        var duration = metrics.get("frame.import.duration").timer();
        double initialCreated = createdRows.count();
        double initialUnchanged = unchangedRows.count();
        long initialJobs = duration.count();
        String csv = fixture()
                .replace("1234925700", Long.toString(FIRST_VALID_ID))
                .replace("2000110255", Long.toString(SECOND_VALID_ID));

        long firstJobId = submit(csv, "../legacy-frames.csv")
                .andExpect(status().isAccepted())
                .andExpect(header().string(HttpHeaders.LOCATION, org.hamcrest.Matchers.matchesPattern(
                        "/api/imports/[1-9][0-9]*")))
                .andExpect(jsonPath("$.fileName").value("legacy-frames.csv"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.totalRows").value(0))
                .andReturn()
                .getResponse()
                .getContentAsString()
                .transform(body -> jobId(body));

        ImportJob completed = awaitTerminal(firstJobId);
        assertThat(completed.status()).isEqualTo(ImportJobStatus.SUCCEEDED);
        assertThat(completed.totalRows()).isEqualTo(2);
        assertThat(completed.createdRows()).isEqualTo(2);
        assertThat(completed.updatedRows()).isZero();
        assertThat(completed.unchangedRows()).isZero();
        assertThat(completed.invalidRows()).isZero();
        assertThat(completed.warningCount()).isZero();
        assertThat(completed.issues()).isEmpty();
        assertThat(completed.issuesTruncated()).isFalse();

        assertThat(frames.findByFrameId(FIRST_VALID_ID).orElseThrow().location().siteNo())
                .isEqualTo("0159");
        assertThat(frames.findByFrameId(SECOND_VALID_ID).orElseThrow().commercial().impactWeight())
                .isNull();
        assertThat(frames.findHistory(FIRST_VALID_ID)).singleElement().satisfies(change -> {
            assertThat(change.source()).isEqualTo(FrameChangeSource.CSV_IMPORT);
            assertThat(change.actor()).isEqualTo("import-operator");
            assertThat(change.importJobId()).isEqualTo(firstJobId);
        });

        mvc.perform(get("/api/imports/{jobId}", firstJobId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.createdRows").value(2))
                .andExpect(jsonPath("$.summary").value(
                        "Created 2, updated 0, unchanged 0; no invalid rows."));

        long secondJobId = jobId(submit(csv, "legacy-frames.csv")
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
        ImportJob repeated = awaitTerminal(secondJobId);
        assertThat(repeated.status()).isEqualTo(ImportJobStatus.SUCCEEDED);
        assertThat(repeated.createdRows()).isZero();
        assertThat(repeated.updatedRows()).isZero();
        assertThat(repeated.unchangedRows()).isEqualTo(2);
        assertThat(frames.findHistory(FIRST_VALID_ID)).hasSize(1);
        await().atMost(Duration.ofSeconds(3)).untilAsserted(() -> {
            assertThat(createdRows.count()).isEqualTo(initialCreated + 2);
            assertThat(unchangedRows.count()).isEqualTo(initialUnchanged + 2);
            assertThat(duration.count()).isEqualTo(initialJobs + 2);
        });
    }

    @Test
    void completesWithErrorsWhileCommittingIndependentValidRows(CapturedOutput output) throws Exception {
        var invalidRows = metrics.get("frame.import.rows").tag("outcome", "invalid").counter();
        double initialInvalid = invalidRows.count();
        long validId = 2_200_002_001L;
        long unusedReservedId = 3_900_000_001L;
        String csv = fixture()
                .replace("1234925700", Long.toString(validId))
                .replace("2000110255", Long.toString(unusedReservedId));

        String privateFilename = "private-import-filename-for-log-check.csv";
        var response = submit(csv, privateFilename).andExpect(status().isAccepted()).andReturn().getResponse();
        long jobId = jobId(response.getContentAsString());
        ImportJob completed = awaitTerminal(jobId);

        assertThat(completed.status()).isEqualTo(ImportJobStatus.COMPLETED_WITH_ERRORS);
        assertThat(completed.totalRows()).isEqualTo(2);
        assertThat(completed.createdRows()).isEqualTo(1);
        assertThat(completed.invalidRows()).isEqualTo(1);
        assertThat(completed.issues()).singleElement().satisfies(issue -> {
            assertThat(issue.line()).isEqualTo(3);
            assertThat(issue.frameId()).isEqualTo(unusedReservedId);
            assertThat(issue.severity()).isEqualTo(ImportIssueSeverity.ERROR);
            assertThat(issue.field()).isEqualTo("frame_id");
            assertThat(issue.code()).isEqualTo("RESERVED_FRAME_ID");
            assertThat(issue.message()).doesNotContain(Long.toString(unusedReservedId));
        });
        assertThat(frames.findByFrameId(validId)).isPresent();
        assertThat(frames.findByFrameId(unusedReservedId)).isEmpty();
        await().atMost(Duration.ofSeconds(3)).untilAsserted(() -> {
            var lines = output.getAll().lines().filter(line -> line.contains("\"message\":\"Import job finished\"")
                    && line.contains("\"importJobId\":\"" + jobId + "\"")).toList();
            assertThat(lines).hasSize(1);
            var entry = objectMapper.readTree(lines.getFirst());
            assertThat(entry.path("requestId").asText()).isEqualTo(response.getHeader("X-Request-ID"));
            assertThat(entry.path("status").asText()).isEqualTo("COMPLETED_WITH_ERRORS");
            assertThat(entry.path("createdRows").asInt()).isEqualTo(1);
            assertThat(entry.path("invalidRows").asInt()).isEqualTo(1);
            assertThat(entry.path("durationMs").isNumber()).isTrue();
            assertThat(output.getAll()).doesNotContain(privateFilename, "Lookers Tower A40");
            assertThat(invalidRows.count()).isEqualTo(initialInvalid + 1);
        });
    }

    @Test
    void rejectsBothOccurrencesOfAnIdWhenOneRowHasTheWrongColumnCount() throws Exception {
        long duplicatedId = 2_200_006_001L;
        long independentId = 2_200_006_002L;
        String[] rows = fixture().replace("1234925700", Long.toString(duplicatedId))
                .replace("2000110255", Long.toString(independentId)).lines().toArray(String[]::new);
        String csv = String.join("\n", rows[0], rows[1], rows[1] + ",extra", rows[2]);

        long id = jobId(submit(csv, "malformed-duplicate.csv")
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
        awaitTerminal(id);

        mvc.perform(get("/api/imports/{jobId}", id))
                .andExpect(jsonPath("$.status").value("COMPLETED_WITH_ERRORS"))
                .andExpect(jsonPath("$.createdRows").value(1))
                .andExpect(jsonPath("$.invalidRows").value(2))
                .andExpect(jsonPath("$.issues[?(@.code == 'DUPLICATE_FRAME_ID')].line",
                        org.hamcrest.Matchers.contains(2, 3)))
                .andExpect(jsonPath("$.issues[?(@.code == 'INVALID_COLUMN_COUNT')].frameId",
                        org.hamcrest.Matchers.contains(duplicatedId)));
        mvc.perform(get("/api/frames/{frameId}", duplicatedId)).andExpect(status().isNotFound());
        mvc.perform(get("/api/frames/{frameId}", independentId)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rejectsLinkChangesToAFrameWhoseRowWasRejected(boolean initiallyLinked) throws Exception {
        long firstId = initiallyLinked ? 2_200_007_003L : 2_200_007_001L;
        long rejectedPeerId = firstId + 1;
        String[] rows = fixture().replace("1234925700", Long.toString(firstId))
                .replace("2000110255", Long.toString(rejectedPeerId)).lines().toArray(String[]::new);
        String linkedFirst = rows[1].replace(",5123637,,", ",5123637," + rejectedPeerId + ",");
        String linkedPeer = rows[2].replace(",5123640,,", ",5123640," + firstId + ",");
        String initial = String.join("\n", rows[0], initiallyLinked ? linkedFirst : rows[1],
                initiallyLinked ? linkedPeer : rows[2]);
        long initialId = jobId(submit(initial, "initial-links.csv")
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
        assertThat(awaitTerminal(initialId).status()).isEqualTo(ImportJobStatus.SUCCEEDED);

        String csv = String.join("\n", rows[0], initiallyLinked ? rows[1] : linkedFirst,
                (initiallyLinked ? linkedPeer : rows[2]).replace(",LIVE,", ",INVALID,"));
        long id = jobId(submit(csv, "links-with-rejected-peer.csv")
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
        awaitTerminal(id);

        mvc.perform(get("/api/imports/{jobId}", id))
                .andExpect(jsonPath("$.status").value("COMPLETED_WITH_ERRORS"))
                .andExpect(jsonPath("$.updatedRows").value(0))
                .andExpect(jsonPath("$.invalidRows").value(2))
                .andExpect(jsonPath("$.issues[0].field").value("linked_frame_ids"));
        var peer = mvc.perform(get("/api/frames/{frameId}", rejectedPeerId))
                .andExpect(jsonPath("$.version").value(0));
        if (initiallyLinked) {
            peer.andExpect(jsonPath("$.linkedFrameIds[0]").value(firstId));
        } else {
            peer.andExpect(jsonPath("$.linkedFrameIds").isEmpty());
        }
        mvc.perform(get("/api/frames/{frameId}/history", rejectedPeerId))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void movesALinkThroughAnOmittedPeerInOneFrameChange() throws Exception {
        long fromId = 2_200_008_001L;
        long toId = 2_200_008_002L;
        long peerId = 2_200_008_003L;
        String[] rows = fixture().lines().toArray(String[]::new);
        String from = rows[1].replace("1234925700", Long.toString(fromId));
        String to = rows[2].replace("2000110255", Long.toString(toId));
        String peer = rows[2].replace("2000110255", Long.toString(peerId));
        String initial = String.join("\n", rows[0],
                from.replace(",5123637,,", ",5123637," + peerId + ","), to,
                peer.replace(",5123640,,", ",5123640," + fromId + ","));
        long initialId = jobId(submit(initial, "before-link-move.csv")
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
        assertThat(awaitTerminal(initialId).status()).isEqualTo(ImportJobStatus.SUCCEEDED);

        String csv = String.join("\n", rows[0], from, to.replace(",5123640,,", ",5123640," + peerId + ","));
        long id = jobId(submit(csv, "move-link.csv")
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
        var report = awaitTerminal(id);

        assertThat(report.status()).isEqualTo(ImportJobStatus.SUCCEEDED);
        assertThat(report.updatedRows()).isEqualTo(2);
        mvc.perform(get("/api/frames/{frameId}", peerId))
                .andExpect(jsonPath("$.linkedFrameIds[0]").value(toId))
                .andExpect(jsonPath("$.version").value(1));
        mvc.perform(get("/api/frames/{frameId}/history", peerId))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].importJobId").value(id))
                .andExpect(jsonPath("$.items[0].fieldChanges[*].field", org.hamcrest.Matchers.contains(
                        "linkedFrameIds." + fromId, "linkedFrameIds." + toId)));
    }

    @Test
    void capsTheStructuredIssueListWithoutChangingTheInvalidRowCount() throws Exception {
        String[] lines = fixture().lines().toArray(String[]::new);
        StringBuilder csv = new StringBuilder(lines[0]).append('\n');
        for (int index = 0; index < 101; index++) {
            csv.append(lines[1]).append('\n');
        }

        long jobId = jobId(submit(csv.toString(), "duplicates.csv")
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
        ImportJob completed = awaitTerminal(jobId);

        assertThat(completed.status()).isEqualTo(ImportJobStatus.COMPLETED_WITH_ERRORS);
        assertThat(completed.invalidRows()).isEqualTo(101);
        assertThat(completed.issues()).hasSize(100);
        assertThat(completed.issues()).extracting(ImportIssue::line)
                .containsExactlyElementsOf(java.util.stream.LongStream.rangeClosed(2, 101)
                        .boxed().toList());
        assertThat(completed.issuesTruncated()).isTrue();
    }

    @Test
    void countsBlankAndInvalidRecordsTowardsTheUploadLimitBeforeCreatingAJob() throws Exception {
        int before = jobCount();
        String[] rows = fixture().replace("1234925700", "2200009001").lines().toArray(String[]::new);
        String atLimit = String.join("\n", rows[0], rows[1], "invalid-row", "") + "\n".repeat(9_998);

        submit(atLimit + "\n", "above-row-limit.csv")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("TOO_MANY_ROWS"));
        assertThat(jobCount()).isEqualTo(before);

        long id = jobId(submit(atLimit, "at-row-limit.csv")
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
        awaitTerminal(id);
        mvc.perform(get("/api/imports/{jobId}", id))
                .andExpect(jsonPath("$.status").value("COMPLETED_WITH_ERRORS"))
                .andExpect(jsonPath("$.totalRows").value(10_000))
                .andExpect(jsonPath("$.createdRows").value(1))
                .andExpect(jsonPath("$.invalidRows").value(9_999))
                .andExpect(jsonPath("$.issues.length()").value(100))
                .andExpect(jsonPath("$.issuesTruncated").value(true));
    }

    @Test
    void keepsCellValuesOutOfHeaderErrorsWhenTheHeaderIsMissing() throws Exception {
        int before = jobCount();
        String cellValue = "private-board-description";
        var response = submit(String.join(",", "2200010001", cellValue, cellValue), "no-header.csv")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CSV_HEADER_INVALID"))
                .andReturn().getResponse();

        assertThat(response.getContentAsString()).doesNotContain(cellValue, "2200010001");
        var errors = objectMapper.readTree(response.getContentAsString()).get("errors");
        assertThat(errors).anySatisfy(error -> {
            assertThat(error.get("code").asText()).isEqualTo("UNKNOWN_HEADER");
            assertThat(error.get("field").asText()).isEqualTo("header[2]");
        }).anySatisfy(error -> {
            assertThat(error.get("code").asText()).isEqualTo("DUPLICATE_HEADER");
            assertThat(error.get("field").asText()).isEqualTo("header[2]");
        });
        assertThat(jobCount()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rejectsMalformedCsvWithoutEchoingTheCell(boolean afterValidHeader) throws Exception {
        int before = jobCount();
        String cellValue = "private-quoted-board-description";
        String prefix = afterValidHeader ? fixture().lines().findFirst().orElseThrow() + "\n" : "";
        var response = submit(prefix + "\"" + cellValue, "unclosed-quote.csv")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("CSV_INVALID"))
                .andReturn().getResponse();

        assertThat(response.getContentAsString()).doesNotContain(cellValue);
        assertThat(jobCount()).isEqualTo(before);
    }

    @Test
    void rejectsCsvThatIsNotUtf8BeforeCreatingAJob() throws Exception {
        int before = jobCount();
        MockMultipartFile file = new MockMultipartFile("file", "invalid-utf8.csv", "text/csv",
                new byte[] {(byte) 0xC3, 0x28});

        mvc.perform(multipart("/api/imports").file(file))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("CSV_INVALID"));
        assertThat(jobCount()).isEqualTo(before);
    }

    @Test
    void rejectsInvalidHeadersAndOversizedFilesBeforeCreatingAJob() throws Exception {
        int before = jobCount();
        String csv = fixture();
        String invalidHeader = csv.replaceFirst("frame_id,", "frame_id,unexpected,");

        submit(invalidHeader, "bad-header.csv")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("CSV_HEADER_INVALID"))
                .andExpect(jsonPath("$.errors[0].code").value("UNKNOWN_HEADER"));
        assertThat(jobCount()).isEqualTo(before);

        MockMultipartFile oversized = new MockMultipartFile(
                "file", "too-large.csv", "text/csv",
                new byte[(int) ImportFileStorage.MAX_FILE_BYTES + 1]);
        mvc.perform(multipart("/api/imports")
                        .file(oversized)
                        .header("X-User", "import-operator"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("IMPORT_FILE_TOO_LARGE"));
        assertThat(jobCount()).isEqualTo(before);
    }

    @Test
    void rejectsAnInvalidActorOrMissingFileAndReturnsNotFoundForUnknownJobs() throws Exception {
        int before = jobCount();
        MockMultipartFile file = csvFile(fixture(), "frames.csv");

        mvc.perform(multipart("/api/imports").file(file).header("X-User", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ACTOR"));
        mvc.perform(multipart("/api/imports").header("X-User", "import-operator"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMPORT_FILE_REQUIRED"));
        mvc.perform(get("/api/imports/9000000000"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("IMPORT_JOB_NOT_FOUND"));
        mvc.perform(get("/api/imports/0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.detail").value(
                        "The import job ID must be a positive 64-bit integer."));
        assertThat(jobCount()).isEqualTo(before);
    }

    @Test
    void carriesAnonymousAttributionFromSubmissionIntoHistory() throws Exception {
        long frameId = 2_200_005_001L;
        String csv = fixture().replace("1234925700", Long.toString(frameId))
                .replace("2000110255", "2200005002");
        MvcResult submitted = mvc.perform(multipart("/api/imports").file(csvFile(csv, "anonymous.csv")))
                .andExpect(status().isAccepted())
                .andReturn();
        long id = jobId(submitted.getResponse().getContentAsString());

        ImportJob completed = awaitTerminal(id);
        assertThat(completed.status()).isEqualTo(ImportJobStatus.SUCCEEDED);
        assertThat(completed.actor()).isEqualTo("anonymous");
        assertThat(frames.findHistory(frameId)).singleElement().satisfies(change -> {
            assertThat(change.actor()).isEqualTo("anonymous");
            assertThat(change.importJobId()).isEqualTo(id);
        });
    }

    private org.springframework.test.web.servlet.ResultActions submit(String csv, String fileName) throws Exception {
        return mvc.perform(multipart("/api/imports")
                .file(csvFile(csv, fileName))
                .header("X-User", "import-operator"));
    }

    private static MockMultipartFile csvFile(String csv, String fileName) {
        return new MockMultipartFile(
                "file", fileName, "text/csv", csv.getBytes(StandardCharsets.UTF_8));
    }

    private long jobId(String responseBody) {
        try {
            return objectMapper.readTree(responseBody).get("id").longValue();
        } catch (IOException exception) {
            throw new AssertionError(exception);
        }
    }

    private ImportJob awaitTerminal(long jobId) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < deadline) {
            ImportJob job = jobs.find(jobId).orElseThrow();
            if (job.status() == ImportJobStatus.SUCCEEDED
                    || job.status() == ImportJobStatus.COMPLETED_WITH_ERRORS
                    || job.status() == ImportJobStatus.FAILED) {
                return job;
            }
            Thread.sleep(20);
        }
        return fail("Import Job %s did not finish", jobId);
    }

    private int jobCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM import_job", Integer.class);
    }

    private static String fixture() throws IOException {
        try (var source = ImportApiIntegrationTest.class
                .getResourceAsStream("/importing/valid-legacy-rows.csv")) {
            if (source == null) {
                throw new IllegalStateException("Missing import fixture");
            }
            return new String(source.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
