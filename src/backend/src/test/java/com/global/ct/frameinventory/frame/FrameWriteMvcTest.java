package com.global.ct.frameinventory.frame;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.global.ct.frameinventory.common.CurrentUser;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(FrameController.class)
@Import(CurrentUser.class)
class FrameWriteMvcTest {

    private static final long FRAME_ID = 3_000_000_001L;
    private static final String FRAME_PATH = "/api/frames/" + FRAME_ID;
    private static final String ETAG = "\"frame-3000000001-v0\"";
    private static final String EMPTY_REPLACEMENT = """
            {"status":"DRAFT","location":{},"format":{},"commercial":{},"externalReferences":[]}
            """;

    @Autowired private MockMvc mvc;
    @MockitoBean private FrameService frames;
    @MockitoBean private FrameSearchService search;

    @Test
    void createsAndFetchesAFrameWithItsLocationAndStrongTag() throws Exception {
        var empty = FrameSnapshot.empty();
        var now = Instant.parse("2026-11-29T09:00:00Z");
        var draft = new Frame(FRAME_ID, null, FrameStatus.DRAFT, null, now, now, 0,
                empty.location(), empty.format(), empty.commercial(), empty.externalReferences(), empty.linkedFrameIds());
        when(frames.create(any(), eq("anonymous"))).thenReturn(draft);
        when(frames.get(FRAME_ID)).thenReturn(draft);

        mvc.perform(post("/api/frames").contentType(MediaType.APPLICATION_JSON).content("""
                {"status":"DRAFT"}
                """))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, FRAME_PATH))
                .andExpect(header().string(HttpHeaders.ETAG, ETAG))
                .andExpect(jsonPath("$.status").value("DRAFT"));

        mvc.perform(get(FRAME_PATH))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, ETAG));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{",
        "{\"status\":\"draft\"}",
        "{\"status\":\" DRAFT \"}",
        "{\"status\":\"DRAFT\",\"format\":{\"displayType\":\" DIGITAL \"}}",
        "{\"status\":0}",
        "{\"status\":\"DRAFT\",\"frameId\":123}",
        "{\"status\":\"DRAFT\",\"description\":123}",
        "{\"status\":\"DRAFT\",\"format\":{\"numberOfSlots\":1.5}}",
        "{\"status\":\"DRAFT\",\"format\":{\"numberOfSlots\":\"6\"}}",
        "{\"status\":\"DRAFT\",\"commercial\":{\"premium\":1}}",
        "{\"status\":\"DRAFT\",\"location\":{\"siteNo\":true}}",
        "{\"status\":\"DRAFT\",\"format\":{\"sizeGroupCode\":\"006\"}}",
        "{\"status\":\"DRAFT\"} {}"
    })
    void rejectsMalformedOrCoercedJson(String body) throws Exception {
        mvc.perform(post("/api/frames")
                        .header("X-User", "inventory-operator")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.instance").value("/api/frames"))
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void rejectsServerOwnedFieldsInAReplacement() throws Exception {
        mvc.perform(put(FRAME_PATH).header(HttpHeaders.IF_MATCH, ETAG).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"DRAFT","location":{},"format":{},"commercial":{},
                                 "externalReferences":[],"version":0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @ParameterizedTest
    @MethodSource("invalidIfMatchValues")
    void rejectsMissingOrMalformedIfMatch(String ifMatch, int expectedStatus, String code) throws Exception {
        var replacement = put(FRAME_PATH).contentType(MediaType.APPLICATION_JSON).content(EMPTY_REPLACEMENT);
        if (ifMatch != null) {
            replacement.header(HttpHeaders.IF_MATCH, ifMatch);
        }
        mvc.perform(replacement)
                .andExpect(status().is(expectedStatus))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value(code));
    }

    private static Stream<Arguments> invalidIfMatchValues() {
        return Stream.of(
                Arguments.of(null, 428, "PRECONDITION_REQUIRED"),
                Arguments.of(" ", 400, "INVALID_PRECONDITION"),
                Arguments.of("*", 400, "INVALID_PRECONDITION"),
                Arguments.of("\"opaque\", *", 400, "INVALID_PRECONDITION"),
                Arguments.of("frame-3000000000-v0", 400, "INVALID_PRECONDITION"),
                Arguments.of("\"unclosed-quote", 400, "INVALID_PRECONDITION"));
    }

    @Test
    void mapsAStaleEditToPreconditionFailed() throws Exception {
        when(frames.replace(eq(FRAME_ID), any(), any(), eq("anonymous")))
                .thenThrow(new FrameVersionConflictException(FRAME_ID));

        mvc.perform(put(FRAME_PATH).header(HttpHeaders.IF_MATCH, ETAG)
                        .contentType(MediaType.APPLICATION_JSON).content(EMPTY_REPLACEMENT))
                .andExpect(status().isPreconditionFailed())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FRAME_VERSION_CONFLICT"));
    }
}
