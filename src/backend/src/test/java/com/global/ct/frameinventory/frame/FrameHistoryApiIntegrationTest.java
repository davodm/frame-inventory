package com.global.ct.frameinventory.frame;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.global.ct.frameinventory.MariaDbIntegrationTest;
import com.global.ct.frameinventory.importing.ImportJobStore;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class FrameHistoryApiIntegrationTest extends MariaDbIntegrationTest {

    private static final Instant CHANGE_TIME = Instant.parse("2026-11-29T13:30:00.123456Z");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private FrameStore frames;

    @Autowired
    private FrameService frameService;

    @Autowired
    private ImportJobStore jobs;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void filtersBeforePagingAndUsesEventIdToBreakTimestampTies() throws Exception {
        long frameId = 2_300_006_001L;
        long jobId = jobs.createPending("history.csv", "import-operator", CHANGE_TIME).id();
        Frame initial = save(frameId, 0, "Initial", FrameChangeType.CREATED, FrameChangeSource.CSV_IMPORT, jobId,
                new FieldChange("retiredField", "Old label", null, "imported"));
        Frame edited = save(frameId, initial.version(), "Edited", FrameChangeType.UPDATED, FrameChangeSource.UI, null,
                new FieldChange("description", "Description", "Initial", "Edited"));
        save(frameId, edited.version(), "Reimported", FrameChangeType.UPDATED, FrameChangeSource.CSV_IMPORT, jobId,
                new FieldChange("description", "Description", "Edited", "Reimported"));
        jdbc.update("""
                UPDATE frame_change
                SET changed_at = ?
                WHERE frame_pk = (SELECT id FROM frame WHERE frame_id = ?)
                """, java.sql.Timestamp.from(CHANGE_TIME), frameId);

        mvc.perform(get("/api/frames/{frameId}/history", frameId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].frameVersion", contains(2, 1, 0)))
                .andExpect(jsonPath("$.items[0].frameId").value(is(frameId), Long.class))
                .andExpect(jsonPath("$.items[0].changedAt").value(CHANGE_TIME.toString()))
                .andExpect(jsonPath("$.items[1].source").value("UI"))
                .andExpect(jsonPath("$.items[1].actor").value("editor"))
                .andExpect(jsonPath("$.items[1].importJobId").value(nullValue()))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));

        String firstPage = mvc.perform(get("/api/frames/{frameId}/history", frameId)
                        .param("source", "CSV_IMPORT").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].type").value("UPDATED"))
                .andExpect(jsonPath("$.items[0].source").value("CSV_IMPORT"))
                .andExpect(jsonPath("$.items[0].actor").value("import-operator"))
                .andExpect(jsonPath("$.items[0].importJobId").value(is(jobId), Long.class))
                .andExpect(jsonPath("$.items[0].frameVersion").value(2))
                .andExpect(jsonPath("$.items[0].fieldChanges[0].field").value("description"))
                .andExpect(jsonPath("$.items[0].fieldChanges[0].label").value("Description"))
                .andExpect(jsonPath("$.items[0].fieldChanges[0].from").value("Edited"))
                .andExpect(jsonPath("$.items[0].fieldChanges[0].to").value("Reimported"))
                .andExpect(jsonPath("$.nextCursor").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String cursor = json.readTree(firstPage).get("nextCursor").asText();

        mvc.perform(get("/api/frames/{frameId}/history", frameId)
                        .param("source", "CSV_IMPORT").param("limit", "1").param("cursor", cursor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].frameVersion").value(0))
                .andExpect(jsonPath("$.items[0].fieldChanges[0].label").value("retiredField"))
                .andExpect(jsonPath("$.items[0].fieldChanges[0].from").value(nullValue()))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));

        mvc.perform(get("/api/frames/{frameId}/history", frameId).param("source", "UI"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].frameVersion", contains(1)));
        mvc.perform(get("/api/frames/{frameId}/history", frameId).param("cursor", cursor).param("source", "UI"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
        mvc.perform(get("/api/frames/{frameId}/history", frameId + 1)
                        .param("cursor", cursor).param("source", "CSV_IMPORT"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
    }

    @Test
    void distinguishesAnEmptyFilteredPageFromAnUnknownFrame() throws Exception {
        long frameId = 2_300_006_003L;
        save(frameId, 0, "Initial", FrameChangeType.CREATED, FrameChangeSource.UI, null,
                new FieldChange("description", "Description", null, "Initial"));

        mvc.perform(get("/api/frames/{frameId}/history", frameId).param("source", "CSV_IMPORT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
        mvc.perform(get("/api/frames/{frameId}/history", Long.MAX_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FRAME_NOT_FOUND"));
    }

    @ParameterizedTest
    @CsvSource({"source,invalid", "source,''", "source,ui", "limit,0", "limit,101", "limit,x",
                "limit,0x10", "limit,''", "cursor,bad"})
    void rejectsInvalidHistoryQueries(String parameter, String value) throws Exception {
        mvc.perform(get("/api/frames/2300006004/history").param(parameter, value))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.errors[0].field").value(parameter));
    }

    @Test
    void rejectsRepeatedSourceValues() throws Exception {
        mvc.perform(get("/api/frames/2300006004/history").param("source", "UI", "CSV_IMPORT"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.errors[0].field").value("source"));
    }

    @Test
    void rejectsAMisspelledSourceFilter() throws Exception {
        long frameId = 2_300_006_005L;
        save(frameId, 0, "Initial", FrameChangeType.CREATED, FrameChangeSource.UI, null,
                new FieldChange("description", "Description", null, "Initial"));

        mvc.perform(get("/api/frames/{frameId}/history", frameId).param("soruce", "CSV_IMPORT"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.errors[0].field").value("query"));
    }

    @Test
    void serviceReturnsOnlyPageItemsAndTheContinuationCursor() {
        long frameId = 2_300_006_006L;
        Frame initial = save(frameId, 0, "Initial", FrameChangeType.CREATED, FrameChangeSource.UI, null,
                new FieldChange("description", "Description", null, "Initial"));
        save(frameId, initial.version(), "Edited", FrameChangeType.UPDATED, FrameChangeSource.UI, null,
                new FieldChange("description", "Description", "Initial", "Edited"));

        var first = frameService.history(frameId, FrameChangeSource.UI, null, 1);

        assertThat(first.items()).extracting(FrameChange::frameVersion).containsExactly(1L);
        assertThat(first.nextCursor()).isNotBlank();
        var before = FrameHistoryCursor.decode(frameId, FrameChangeSource.UI, first.nextCursor());
        var last = frameService.history(frameId, FrameChangeSource.UI, before, 1);
        assertThat(last.items()).extracting(FrameChange::frameVersion).containsExactly(0L);
        assertThat(last.nextCursor()).isNull();
    }

    private Frame save(long frameId, long version, String description, FrameChangeType type, FrameChangeSource source,
            Long importJobId, FieldChange change) {
        FrameSnapshot empty = FrameSnapshot.empty();
        Frame frame = new Frame(frameId, description, FrameStatus.DRAFT, null, CHANGE_TIME, CHANGE_TIME, version,
                empty.location(), empty.format(), empty.commercial(), List.of(), Set.of());
        String actor = source == FrameChangeSource.UI ? "editor" : "import-operator";
        return frames.save(new FrameWrite(frame,
                new FrameChangeDraft(type, source, actor, importJobId, List.of(change))));
    }
}
