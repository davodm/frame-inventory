package com.global.ct.frameinventory.importing;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.global.ct.frameinventory.common.CurrentUser;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ImportController.class)
@Import(CurrentUser.class)
class ImportMvcTest {

    @Autowired private MockMvc mvc;
    @MockitoBean private ImportSubmissionService submissions;
    @MockitoBean private ImportJobStore jobs;

    @Test
    void acceptsAMultipartFileAndReturnsThePendingJobLocation() throws Exception {
        var pending = new ImportJob(42L, "inventory.csv", "import-operator", ImportJobStatus.PENDING,
                Instant.parse("2026-11-29T09:00:00Z"), null, null, 0, 0, 0, 0, 0, 0, null, List.of(), false, 0);
        when(submissions.submit(any(), eq("import-operator"))).thenReturn(pending);

        mvc.perform(multipart("/api/imports").file(csvPart("file")).header("X-User", "import-operator"))
                .andExpect(status().isAccepted())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/imports/42"))
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void rejectsACsvSentUnderTheWrongMultipartField() throws Exception {
        mvc.perform(multipart("/api/imports").file(csvPart("upload")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("IMPORT_FILE_REQUIRED"));

        verifyNoInteractions(submissions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"file", "attachment"})
    void rejectsMultipleFilesBeforeSubmission(String secondField) throws Exception {
        mvc.perform(multipart("/api/imports").file(csvPart("file")).file(csvPart(secondField))
                        .header("X-Request-ID", "duplicate-import-files"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string("X-Request-ID", "duplicate-import-files"))
                .andExpect(jsonPath("$.code").value("IMPORT_FILE_COUNT_INVALID"))
                .andExpect(jsonPath("$.traceId").value("duplicate-import-files"));

        verifyNoInteractions(submissions, jobs);
    }

    private static MockMultipartFile csvPart(String field) {
        return new MockMultipartFile(field, "inventory.csv", "text/csv", "frame_id\n7\n".getBytes(StandardCharsets.UTF_8));
    }
}
