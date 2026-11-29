package com.global.ct.frameinventory.frame;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.global.ct.frameinventory.MariaDbIntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
class FrameEditApiIntegrationTest extends MariaDbIntegrationTest {

    private static final String EMPTY_REPLACEMENT = """
            {"status":"DRAFT","location":{},"format":{},"commercial":{},"externalReferences":[]}
            """;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FrameStore store;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void replacesEditableStateAndRecordsOnlyChangedFields() throws Exception {
        MvcResult created = createDraft("""
                {
                  "status": "DRAFT",
                  "description": "Old description",
                  "location": {"postcode": "SE1 8SW"},
                  "format": {"formatCode": "6_SHEET"},
                  "commercial": {"premium": true},
                  "externalReferences": [
                    {"system": "PRICING", "type": "PRICE_ENTITY", "value": "OLD"}
                  ]
                }
                """);
        String path = created.getResponse().getHeader(HttpHeaders.LOCATION);
        String originalTag = created.getResponse().getHeader(HttpHeaders.ETAG);
        var before = objectMapper.readTree(created.getResponse().getContentAsString());

        MvcResult updated = replace(path, originalTag, """
                {
                  "status": "DRAFT",
                  "location": {"town": "London"},
                  "format": {},
                  "commercial": {"premium": null},
                  "externalReferences": []
                }
                """)
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.ETAG))
                .andExpect(header().doesNotExist(HttpHeaders.LAST_MODIFIED))
                .andExpect(jsonPath("$.description").value((String) null))
                .andExpect(jsonPath("$.location.postcode").value((String) null))
                .andExpect(jsonPath("$.location.town").value("London"))
                .andExpect(jsonPath("$.format.formatCode").value((String) null))
                .andExpect(jsonPath("$.format.sizeGroupCode").value((String) null))
                .andExpect(jsonPath("$.commercial.premium").value((Boolean) null))
                .andExpect(jsonPath("$.externalReferences").isEmpty())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.version").value(1))
                .andReturn();

        var after = objectMapper.readTree(updated.getResponse().getContentAsString());
        long frameId = before.get("frameId").longValue();
        assertThat(after.get("frameId")).isEqualTo(before.get("frameId"));
        assertThat(after.get("createdAt")).isEqualTo(before.get("createdAt"));
        Instant updatedAt = Instant.parse(after.get("updatedAt").asText());
        assertThat(updatedAt).isAfter(Instant.parse(before.get("updatedAt").asText()));

        mvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"frame-" + frameId + "-v1\""))
                .andExpect(content().string(updated.getResponse().getContentAsString()));

        var history = store.findHistory(frameId);
        assertThat(history).extracting(FrameChange::type)
                .containsExactly(FrameChangeType.UPDATED, FrameChangeType.CREATED);
        FrameChange change = history.getFirst();
        assertThat(change.frameVersion()).isEqualTo(1);
        assertThat(change.actor()).isEqualTo("frame-editor");
        assertThat(change.source()).isEqualTo(FrameChangeSource.UI);
        assertThat(change.changedAt()).isEqualTo(updatedAt);
        assertThat(change.fieldChanges()).containsExactlyInAnyOrder(
                new FieldChange("description", "Description", "Old description", null),
                new FieldChange("location.postcode", "Postcode", "SE1 8SW", null),
                new FieldChange("location.town", "Town / city", null, "London"),
                new FieldChange("format.formatCode", "Format", "6_SHEET", null),
                new FieldChange("commercial.premium", "Premium", "true", null),
                new FieldChange("externalReferences.PRICING.PRICE_ENTITY", "Price entity ID", "OLD", null));
    }

    @Test
    void keepsVersionAndHistoryWhenOnlyDecimalScaleAndReferenceOrderDiffer() throws Exception {
        MvcResult created = createDraft("""
                {
                  "status":"DRAFT",
                  "format":{"formatCode":"6_SHEET"},
                  "commercial":{"impactWeight":1.00,"productionRateCard":123.50},
                  "externalReferences":[
                    {"system":"PRICING","type":"PRICE_ENTITY","value":"A"},
                    {"system":"BROADSIGN","type":"FRAME","value":"B"}
                  ]
                }
                """);
        String path = location(created);
        String tag = etag(created);
        String original = created.getResponse().getContentAsString();
        replace(path, tag, """
                {
                  "status":"DRAFT","location":{},
                  "format":{"formatCode":"6_SHEET"},
                  "commercial":{"impactWeight":1,"productionRateCard":123.5},
                  "externalReferences":[
                    {"system":"BROADSIGN","type":"FRAME","value":"B"},
                    {"system":"PRICING","type":"PRICE_ENTITY","value":"A"}
                  ]
                }
                """)
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.ETAG))
                .andExpect(content().string(original));

        mvc.perform(get(path))
                .andExpect(header().string(HttpHeaders.ETAG, tag))
                .andExpect(content().string(original));
        assertThat(store.findHistory(frameId(created))).extracting(FrameChange::type)
                .containsExactly(FrameChangeType.CREATED);
    }

    @Test
    void advancesVersionForAnExternalReferenceOnlyEdit() throws Exception {
        MvcResult created = createDraft("""
                {
                  "status":"DRAFT",
                  "externalReferences":[{"system":"BROADSIGN","type":"FRAME","value":"Ab"}]
                }
                """);
        replace(location(created), etag(created), """
                {
                  "status":"DRAFT","location":{},"format":{},"commercial":{},
                  "externalReferences":[{"system":"BROADSIGN","type":"FRAME","value":"ab"}]
                }
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.externalReferences[0].value").value("ab"));

        mvc.perform(get(location(created)))
                .andExpect(header().string(HttpHeaders.ETAG, "\"frame-" + frameId(created) + "-v1\""))
                .andExpect(jsonPath("$.externalReferences[0].value").value("ab"));
        assertThat(store.findHistory(frameId(created)).getFirst().fieldChanges())
                .containsExactly(new FieldChange("externalReferences.BROADSIGN.FRAME", "Broadsign frame ID", "Ab", "ab"));
    }

    @Test
    void editsLinkedImportedFramesIndependentlyWithStatusAndLinksIntact() throws Exception {
        long linkedFrameId = 1_301_000_001L;
        long frameId = 1_301_000_002L;
        seedImportedFrame(linkedFrameId, FrameStatus.LIVE, null, Set.of());
        seedImportedFrame(frameId, FrameStatus.LIVE, null, Set.of(linkedFrameId));

        String path = "/api/frames/" + frameId;
        String linkedPath = "/api/frames/" + linkedFrameId;
        String tag = etag(mvc.perform(get(path)).andExpect(status().isOk()).andReturn());
        String linkedTag = etag(mvc.perform(get(linkedPath)).andExpect(status().isOk()).andReturn());
        String replacement = """
                {
                  "status":"LIVE","description":"Updated live frame",
                  "location":{},"format":{},"commercial":{},"externalReferences":[]
                }
                """;
        List<MvcResult> edits = runTogether(
                () -> replace(path, tag, replacement).andReturn(),
                () -> replace(linkedPath, linkedTag, replacement).andReturn());
        assertThat(edits).extracting(result -> result.getResponse().getStatus()).containsExactly(200, 200);
        assertLinkedFrame(path, linkedFrameId, 1);
        assertLinkedFrame(linkedPath, frameId, 2);
    }

    @Test
    void aPeerLinkChangeInvalidatesTheOldTag() throws Exception {
        long frameId = 1_301_000_003L;
        long peerId = 1_301_000_004L;
        seedImportedFrame(frameId, FrameStatus.DRAFT, null, Set.of());
        String path = "/api/frames/" + frameId;
        String original = etag(mvc.perform(get(path)).andExpect(status().isOk()).andReturn());

        seedImportedFrame(peerId, FrameStatus.DRAFT, null, Set.of(frameId));

        mvc.perform(get(path).header(HttpHeaders.IF_NONE_MATCH, original))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"frame-" + frameId + "-v1\""))
                .andExpect(jsonPath("$.linkedFrameIds[0]").value(is(peerId), Long.class))
                .andExpect(jsonPath("$.version").value(1));
        replace(path, original, EMPTY_REPLACEMENT)
                .andExpect(status().isPreconditionFailed());
        assertThat(store.findHistory(frameId)).extracting(FrameChange::type)
                .containsExactly(FrameChangeType.UPDATED, FrameChangeType.CREATED);
    }

    @ParameterizedTest
    @EnumSource(value = FrameStatus.class, names = {"PENDING", "MAINTENANCE", "BLOCKED"})
    void requiresAReasonWhenEditingAFrameInAStatusThatNeedsOne(FrameStatus frameStatus) throws Exception {
        long frameId = 1_301_000_100L + frameStatus.ordinal();
        seedImportedFrame(frameId, frameStatus, "Original reason", Set.of());
        String path = "/api/frames/" + frameId;
        String tag = etag(mvc.perform(get(path)).andExpect(status().isOk()).andReturn());
        String replacement = EMPTY_REPLACEMENT.replace("\"DRAFT\"", "\"" + frameStatus + "\"");

        replace(path, tag, replacement)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].field").value("statusReason"))
                .andExpect(jsonPath("$.errors[0].code").value("REQUIRED_FOR_STATUS"));
        replace(path, tag, withProperty(replacement, "\"statusReason\":\"  \""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].code").value("REQUIRED_FOR_STATUS"));
        replace(path, tag, withProperty(replacement, "\"statusReason\":\"Reason updated\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(frameStatus.name()))
                .andExpect(jsonPath("$.statusReason").value("Reason updated"))
                .andExpect(jsonPath("$.version").value(1));
        assertThat(store.findHistory(frameId)).extracting(FrameChange::frameVersion).containsExactly(1L, 0L);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"status":"DRAFT","format":{},"commercial":{},"externalReferences":[]} | location | REQUIRED
            {"status":"DRAFT","location":{},"format":null,"commercial":{},"externalReferences":[]} | format | REQUIRED
            {"status":"DRAFT","location":{},"format":{},"commercial":{},"externalReferences":null} | externalReferences | REQUIRED
            {"status":"DRAFT","location":{"coordinates":{"latitude":1}},"format":{},"commercial":{},"externalReferences":[]} | location.coordinates.longitude | REQUIRED
            {"status":"DRAFT","location":{},"format":{"formatCode":"UNKNOWN"},"commercial":{},"externalReferences":[]} | format.formatCode | UNKNOWN_FORMAT
            {"status":"LIVE","location":{},"format":{},"commercial":{},"externalReferences":[]} | status | STATUS_CHANGE_UNSUPPORTED
            """)
    void rejectsInvalidReplacementsWithoutAFrameChange(String body, String field, String code) throws Exception {
        MvcResult created = createDraft("""
                {"status":"DRAFT"}
                """);
        replace(location(created), etag(created), body)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FRAME_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].code").value(code));
        assertThat(store.findHistory(frameId(created))).hasSize(1);
    }

    @ParameterizedTest
    @MethodSource("invalidIfMatchValues")
    void rejectsMissingOrMalformedIfMatch(String ifMatch, int expectedStatus, String code) throws Exception {
        MvcResult created = createDraft("""
                {"status":"DRAFT"}
                """);
        replace(location(created), ifMatch, EMPTY_REPLACEMENT)
                .andExpect(status().is(expectedStatus))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value(code));
        assertThat(store.findHistory(frameId(created))).hasSize(1);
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

    @ParameterizedTest
    @ValueSource(strings = {"weak", "another-frame", "opaque,tag"})
    void rejectsValidEntityTagsThatDoNotStronglyMatch(String variant) throws Exception {
        MvcResult created = createDraft("""
                {"status":"DRAFT"}
                """);
        String partialMatch = switch (variant) {
            case "weak" -> "W/" + etag(created);
            case "another-frame" -> "\"frame-1-v0\"";
            default -> "\"" + variant + "\"";
        };
        replace(location(created), partialMatch, EMPTY_REPLACEMENT)
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.code").value("FRAME_VERSION_CONFLICT"));
        assertThat(store.findHistory(frameId(created))).hasSize(1);
    }

    @Test
    void acceptsOneStrongMatchAcrossMultipleIfMatchValues() throws Exception {
        MvcResult created = createDraft("""
                {"status":"DRAFT"}
                """);
        String tag = etag(created);
        mvc.perform(put(location(created))
                        .header("X-User", "frame-editor")
                        .header(HttpHeaders.IF_MATCH, "W/" + tag + ", \"opaque,tag\"", tag)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withProperty(EMPTY_REPLACEMENT, "\"description\":\"Updated\"")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void rejectsAStaleTagEvenIfTheRequestedStateIsUnchanged() throws Exception {
        MvcResult created = createDraft("""
                {"status":"DRAFT","description":"Original"}
                """);
        String path = location(created);
        String staleTag = etag(created);
        replace(path, staleTag, EMPTY_REPLACEMENT).andExpect(status().isOk());
        replace(path, staleTag, EMPTY_REPLACEMENT)
                .andExpect(status().isPreconditionFailed())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FRAME_VERSION_CONFLICT"));
        assertThat(store.findHistory(frameId(created))).extracting(FrameChange::frameVersion)
                .containsExactly(1L, 0L);
    }

    @Test
    void reportsNotFoundForAnAbsentFrame() throws Exception {
        replace("/api/frames/9223372036854775807", "\"frame-9223372036854775807-v0\"", EMPTY_REPLACEMENT)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FRAME_NOT_FOUND"));
    }

    @Test
    void defaultsReplacementAttributionToAnonymous() throws Exception {
        MvcResult created = createDraft("""
                {"status":"DRAFT"}
                """);
        mvc.perform(put(location(created))
                        .header(HttpHeaders.IF_MATCH, etag(created))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withProperty(EMPTY_REPLACEMENT, "\"description\":\"Anonymous edit\"")))
                .andExpect(status().isOk());
        assertThat(store.findHistory(frameId(created))).hasSize(2);
        assertThat(store.findHistory(frameId(created)).getFirst().actor()).isEqualTo("anonymous");
    }

    @Test
    void competingEditsWithTheSameTagCommitExactlyOneChange() throws Exception {
        MvcResult created = createDraft("""
                {"status":"DRAFT","description":"Original"}
                """);
        String path = location(created);
        String tag = etag(created);
        List<MvcResult> edits = runTogether(
                () -> replace(path, tag, withProperty(EMPTY_REPLACEMENT, "\"description\":\"First edit\""))
                        .andReturn(),
                () -> replace(path, tag, withProperty(EMPTY_REPLACEMENT, "\"description\":\"Second edit\""))
                        .andReturn());
        assertThat(edits).extracting(result -> result.getResponse().getStatus()).containsExactlyInAnyOrder(200, 412);
        MvcResult first = edits.getFirst();
        MvcResult second = edits.getLast();
        MvcResult success = first.getResponse().getStatus() == 200 ? first : second;
        MvcResult conflict = first.getResponse().getStatus() == 412 ? first : second;
        assertThat(objectMapper.readTree(conflict.getResponse().getContentAsString()).path("code").asText())
                .isEqualTo("FRAME_VERSION_CONFLICT");
        String winningDescription = objectMapper.readTree(success.getResponse().getContentAsString())
                .path("description").asText();
        mvc.perform(get(path))
                .andExpect(jsonPath("$.description").value(winningDescription))
                .andExpect(jsonPath("$.version").value(1));
        assertThat(store.findHistory(frameId(created))).satisfiesExactly(
                change -> assertThat(change.fieldChanges()).containsExactly(
                        new FieldChange("description", "Description", "Original", winningDescription)),
                change -> assertThat(change.type()).isEqualTo(FrameChangeType.CREATED));
    }

    @Test
    void concurrentReferenceAdditionsWithTheSameTagYieldOneConflict() throws Exception {
        MvcResult created = createDraft(EMPTY_REPLACEMENT);
        String path = location(created);
        String tag = etag(created);
        long frameId = frameId(created);
        try (var blocker = dataSource.getConnection();
                var executor = Executors.newFixedThreadPool(2)) {
            blocker.setAutoCommit(false);
            try (var lock = blocker.prepareStatement(
                    "SELECT version FROM frame WHERE frame_id = ? FOR UPDATE")) {
                lock.setLong(1, frameId);
                try (var row = lock.executeQuery()) {
                    assertThat(row.next()).isTrue();
                }
            }
            var first = executor.submit(() -> replace(path, tag, addingReference("first")).andReturn());
            var second = executor.submit(() -> replace(path, tag, addingReference("second")).andReturn());
            try {
                await().atMost(Duration.ofSeconds(8)).untilAsserted(() -> {
                    Integer waitingWrites = jdbc.queryForObject("""
                            SELECT COUNT(*) FROM information_schema.PROCESSLIST
                            WHERE DB = DATABASE() AND ID <> CONNECTION_ID()
                              AND (LOWER(INFO) LIKE 'insert into frame_external_reference%'
                                OR LOWER(INFO) LIKE 'select version from frame%for update%')
                            """, Integer.class);
                    assertThat(waitingWrites).isEqualTo(2);
                });
            } finally {
                blocker.rollback();
            }

            List<MvcResult> edits = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
            assertThat(edits).extracting(result -> result.getResponse().getStatus()).containsExactlyInAnyOrder(200, 412);
            MvcResult success = edits.stream().filter(result -> result.getResponse().getStatus() == 200)
                    .findFirst().orElseThrow();
            String winningValue = objectMapper.readTree(success.getResponse().getContentAsString())
                    .path("externalReferences").get(0).path("value").asText();
            mvc.perform(get(path))
                    .andExpect(jsonPath("$.version").value(1))
                    .andExpect(jsonPath("$.externalReferences[0].value").value(winningValue));
            assertThat(store.findHistory(frameId)).satisfiesExactly(
                    change -> assertThat(change.fieldChanges()).containsExactly(
                            new FieldChange("externalReferences.BROADSIGN.FRAME", "Broadsign frame ID", null, winningValue)),
                    change -> assertThat(change.type()).isEqualTo(FrameChangeType.CREATED));
        }
    }

    private static String addingReference(String value) {
        return """
                {"status":"DRAFT","location":{},"format":{},"commercial":{},
                 "externalReferences":[{"system":"BROADSIGN","type":"FRAME","value":"%s"}]}
                """.formatted(value);
    }

    private void assertLinkedFrame(String path, long linkedFrameId, int version) throws Exception {
        mvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LIVE"))
                .andExpect(jsonPath("$.linkedFrameIds[0]").value(is(linkedFrameId), Long.class))
                .andExpect(jsonPath("$.createdAt").value("2025-01-01T12:00:00Z"))
                .andExpect(jsonPath("$.version").value(version));
    }

    private static List<MvcResult> runTogether(Callable<MvcResult> first, Callable<MvcResult> second)
            throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        List<Callable<MvcResult>> requests = Stream.of(first, second)
                .<Callable<MvcResult>>map(request -> () -> {
                    start.await(5, TimeUnit.SECONDS);
                    return request.call();
                })
                .toList();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var results = executor.invokeAll(requests, 15, TimeUnit.SECONDS);
            return List.of(results.getFirst().get(), results.getLast().get());
        }
    }

    private MvcResult createDraft(String body) throws Exception {
        return mvc.perform(post("/api/frames")
                        .header("X-User", "frame-creator")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
    }

    private ResultActions replace(String path, String ifMatch, String body) throws Exception {
        MockHttpServletRequestBuilder request = put(path)
                .header("X-User", "frame-editor")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (ifMatch != null) {
            request.header(HttpHeaders.IF_MATCH, ifMatch);
        }
        return mvc.perform(request);
    }

    private long frameId(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("frameId").longValue();
    }

    private static String location(MvcResult result) {
        return result.getResponse().getHeader(HttpHeaders.LOCATION);
    }

    private static String etag(MvcResult result) {
        return result.getResponse().getHeader(HttpHeaders.ETAG);
    }

    private static String withProperty(String body, String property) {
        return body.replaceFirst("\\{", "{" + property + ",");
    }

    private void seedImportedFrame(long frameId, FrameStatus status, String reason, Set<Long> linkedIds) {
        Instant importedAt = Instant.parse("2025-01-01T12:00:00Z");
        Frame frame = new Frame(frameId, null, status, reason, importedAt, importedAt, 0,
                new FrameLocation(null, null, null, null, null, null, null, null, null, null, null, null),
                new FrameFormat(null, null, null, null, null, null, null, null, null, null),
                new FrameCommercial(null, null, null, null),
                List.of(), linkedIds);
        store.save(new FrameWrite(frame, new FrameChangeDraft(
                FrameChangeType.CREATED, FrameChangeSource.CSV_IMPORT, "importer", importedAt, null, List.of())));
    }
}
