package com.global.ct.frameinventory.frame.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.global.ct.frameinventory.MariaDbIntegrationTest;
import com.global.ct.frameinventory.frame.DisplayType;
import com.global.ct.frameinventory.frame.ExternalReferenceType;
import com.global.ct.frameinventory.frame.ExternalSystem;
import com.global.ct.frameinventory.frame.Frame;
import com.global.ct.frameinventory.frame.FrameChangeDraft;
import com.global.ct.frameinventory.frame.FrameChangeSource;
import com.global.ct.frameinventory.frame.FrameChangeType;
import com.global.ct.frameinventory.frame.FrameCommercial;
import com.global.ct.frameinventory.frame.FrameEnvironment;
import com.global.ct.frameinventory.frame.FrameExternalReference;
import com.global.ct.frameinventory.frame.FrameFormat;
import com.global.ct.frameinventory.frame.FrameLocation;
import com.global.ct.frameinventory.frame.FrameStatus;
import com.global.ct.frameinventory.frame.FrameStore;
import com.global.ct.frameinventory.frame.FrameWrite;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@Import(OpenSearchTestConfiguration.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FrameSearchApiIntegrationTest extends MariaDbIntegrationTest {

    private static final long WATERLOO = 2_100_000_001L;
    private static final long EAST = 2_100_000_002L;
    private static final long BIRMINGHAM = 2_100_000_003L;
    private static final long LAMBETH = 2_100_000_004L;

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private FrameStore frames;
    @Autowired private FrameIndexRebuilder rebuild;
    @Autowired private OpenSearchFrameIndex index;
    @Autowired private FrameOutboxIndexer indexer;

    @BeforeAll
    void seedSearch() throws Exception {
        save(WATERLOO, "Waterloo Station", "A panel near the ticket hall", "London", "SE1 8SW",
                FrameEnvironment.UNDERGROUND, FrameStatus.LIVE, DisplayType.DIGITAL, 80);
        save(EAST, "Watreloo East", null, "London", "SE1 9SG", FrameEnvironment.RAIL,
                FrameStatus.DRAFT, DisplayType.CLASSIC, 120);
        save(BIRMINGHAM, "Birmingham New Street", null, "Midlands", "B2 4QA", FrameEnvironment.RAIL,
                FrameStatus.LIVE, DisplayType.DIGITAL, 250);
        save(LAMBETH, "Lambeth Road", null, "London", null, FrameEnvironment.ROADSIDE,
                FrameStatus.LIVE, DisplayType.CLASSIC, 100);
        for (int i = 1; i <= 12; i++) {
            save(2_100_001_000L + i, "Regional frame", null, "Region " + i, null, FrameEnvironment.RAIL,
                    FrameStatus.LIVE, DisplayType.DIGITAL, null);
        }
        publishRebuild();
    }

    @Test
    void searchesTextWithTyposAndRanksExactNamesFirst() throws Exception {
        assertThat(ids(get("/api/frames").param("q", "Waterlo"))).startsWith(WATERLOO);
        assertThat(ids(get("/api/frames").param("q", "Waterloo"))).startsWith(WATERLOO).contains(EAST);
        assertThat(ids(search().param("q", "Kenington"))).containsExactly(LAMBETH);
        assertThat(ids(search().param("q", "ticket hall"))).containsExactly(WATERLOO);
    }

    @Test
    void searchesFrameIdsPostcodesAndExternalReferences() throws Exception {
        assertThat(ids(search().param("q", "2100000001"))).containsExactly(WATERLOO);
        assertThat(ids(search().param("q", "2100000010"))).contains(WATERLOO);
        assertThat(ids(search().param("q", "se18sw"))).containsExactly(WATERLOO);
        assertThat(ids(search().param("q", "se1 8sx"))).containsExactly(WATERLOO);
        assertThat(ids(search().param("q", "Ref-0001"))).containsExactly(WATERLOO);
    }

    @Test
    void appliesEachFilterAndCombinesRepeatedValues() throws Exception {
        assertThat(ids(search().param("environment", "UNDERGROUND"))).containsExactly(WATERLOO);
        assertThat(ids(search().param("region", "London"))).containsExactly(WATERLOO, EAST, LAMBETH);
        assertThat(ids(search().param("status", "DRAFT"))).containsExactly(EAST);
        assertThat(ids(search().param("type", "CLASSIC"))).containsExactly(EAST, LAMBETH);
        assertThat(ids(search().param("region", "London").param("environment", "UNDERGROUND", "ROADSIDE")))
                .containsExactly(WATERLOO, LAMBETH);
        assertThat(ids(search().param("minSchoolDistance", "80").param("maxSchoolDistance", "100")))
                .containsExactly(WATERLOO, LAMBETH);
    }

    @Test
    void sortsByFullUpdatePrecisionAndBreaksTiesByFrameId() throws Exception {
        assertThat(ids(get("/api/frames").param("region", "London")))
                .containsExactly(LAMBETH, WATERLOO, EAST);
        assertThat(ids(get("/api/frames").param("region", "London").param("sort", "updatedAt:asc")))
                .containsExactly(WATERLOO, EAST, LAMBETH);
        assertThat(ids(get("/api/frames").param("region", "London").param("sort", "frameId:desc")))
                .containsExactly(LAMBETH, EAST, WATERLOO);
    }

    @Test
    void returnsExactTotalsAndSelfExcludingFacetsIndependentOfPaging() throws Exception {
        mvc.perform(search().param("status", "LIVE").param("region", "London").param("limit", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.facets.status.DRAFT").value(1))
                .andExpect(jsonPath("$.facets.status.BLOCKED").value(0))
                .andExpect(jsonPath("$.facets.region.Midlands").value(1))
                .andExpect(jsonPath("$.facets.region['Region 12']").value(1))
                .andExpect(jsonPath("$.facets.type.CLASSIC").value(1));
        mvc.perform(search().param("region", "Unlisted region"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.facets.region['Unlisted region']").value(0));
    }

    @Test
    void readsEveryRegionWhenTheFirstAggregationTruncatesBuckets() throws Exception {
        for (int i = 1; i <= 260; i++) {
            save(2_500_000_000L + i, "ShardOverflow", null, "Extra region " + i, null, null,
                    FrameStatus.PENDING, null, null);
        }
        publishRebuild();

        JsonNode response = result(search().param("q", "ShardOverflow").param("limit", "1"));
        JsonNode regions = response.get("facets").get("region");
        assertThat(response.get("total").asLong()).isEqualTo(260);
        assertThat(regions.size()).isEqualTo(260);
        assertThat(regions.get("Extra region 260").asLong()).isEqualTo(1);
    }

    @Test
    void cursorKeepsItsSnapshotWhenNewFramesArePublishedThroughTheAlias() throws Exception {
        String cursor = result(search().param("limit", "1")).get("nextCursor").asText();
        long newFirst = WATERLOO - 1;
        save(newFirst, "A new frame", null, null, null, null, FrameStatus.LIVE, null, null);
        publishRebuild();

        assertThat(ids(search().param("limit", "1"))).containsExactly(newFirst);
        assertThat(ids(search().param("limit", "1").param("cursor", cursor))).containsExactly(EAST);
        mvc.perform(search().param("cursor", cursor).param("region", "London"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("cursor"));
    }

    @Test
    void cursorKeepsItsOriginalOrderWhenAnEditMovesAFrameInTheActiveIndex() throws Exception {
        long first = 2_600_000_001L;
        long second = 2_600_000_002L;
        long third = 2_600_000_003L;
        for (long id : List.of(first, second, third)) {
            save(id, "Cursor edit frame", null, "Cursor edit fixture", null, null, FrameStatus.LIVE, null, null);
        }
        publishRebuild();
        String active = index.activeIndex();

        JsonNode page = result(cursorEditSearch().param("limit", "1"));
        assertThat(ids(page)).containsExactly(first);
        List<Long> snapshotIds = new ArrayList<>(ids(page));

        String path = "/api/frames/" + first;
        String etag = mvc.perform(get(path)).andExpect(status().isOk())
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        mvc.perform(put(path).header(HttpHeaders.IF_MATCH, etag).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"LIVE","description":"Updated cursor fixture",
                                 "location":{"region":"Cursor edit fixture"},
                                 "format":{},"commercial":{},"externalReferences":[]}
                                """))
                .andExpect(status().isOk());
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(indexer.deliver(active, null)).isTrue();
            assertThat(ids(cursorEditSearch())).containsExactly(second, third, first);
        });

        for (int remaining = 0; remaining < 2; remaining++) {
            String cursor = page.path("nextCursor").asText();
            assertThat(cursor).isNotBlank();
            page = result(cursorEditSearch().param("limit", "1").param("cursor", cursor));
            snapshotIds.addAll(ids(page));
        }
        assertThat(snapshotIds).containsExactly(first, second, third);
        assertThat(page.path("nextCursor").isNull()).isTrue();
    }

    private List<Long> ids(MockHttpServletRequestBuilder request) throws Exception {
        return ids(result(request));
    }

    private static List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode item : page.get("items")) {
            ids.add(item.get("frameId").asLong());
        }
        return ids;
    }

    private JsonNode result(MockHttpServletRequestBuilder request) throws Exception {
        return json.readTree(mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private static MockHttpServletRequestBuilder search() {
        return get("/api/frames").param("sort", "frameId:asc");
    }

    private static MockHttpServletRequestBuilder cursorEditSearch() {
        return get("/api/frames").param("region", "Cursor edit fixture").param("sort", "updatedAt:asc");
    }

    private void save(long id, String name, String description, String region, String postcode,
                      FrameEnvironment environment, FrameStatus status, DisplayType type, Integer schoolDistance) {
        Instant updatedAt = Instant.parse("2026-11-29T09:00:00.123456Z");
        if (id == LAMBETH) {
            updatedAt = updatedAt.plusNanos(1_000);
        }
        String address = id == LAMBETH ? "Kennington Road" : null;
        List<FrameExternalReference> references = id == WATERLOO
                ? List.of(new FrameExternalReference(ExternalSystem.PRICING, ExternalReferenceType.PRICE_ENTITY,
                        "Ref-0001")) : List.of();
        String statusReason = status == FrameStatus.PENDING ? "Fixture pending" : null;
        var frame = new Frame(id, description, status, statusReason, updatedAt, updatedAt, 0,
                new FrameLocation(null, null, name, address, region, null, region, postcode, null, environment,
                        schoolDistance, null),
                new FrameFormat(null, null, type, null, null, null, null, null, null, null),
                new FrameCommercial(null, null, null, null), references, Set.of());
        frames.save(new FrameWrite(frame, new FrameChangeDraft(FrameChangeType.CREATED, FrameChangeSource.UI,
                "test", null, List.of())));
    }

    private void publishRebuild() throws Exception {
        var build = rebuild.begin();
        while (!build.scanComplete) {
            rebuild.backfill(build);
        }
        rebuild.verify(build);
        index.publish(build.name);
    }
}
