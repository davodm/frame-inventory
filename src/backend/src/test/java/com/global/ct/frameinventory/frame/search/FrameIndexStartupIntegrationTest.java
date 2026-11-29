package com.global.ct.frameinventory.frame.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.global.ct.frameinventory.MariaDbIntegrationTest;
import eu.rekawek.toxiproxy.Proxy;
import eu.rekawek.toxiproxy.model.ToxicDirection;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(ProxiedOpenSearchTestConfiguration.class)
@TestPropertySource(inheritProperties = false, properties = "app.search.worker-enabled=true")
class FrameIndexStartupIntegrationTest extends MariaDbIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private SearchPort search;
    @Autowired private Proxy proxy;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void backendStartsAndPublishesItsFirstIndexWhenOpenSearchRecovers() throws Exception {
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/search")).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/frames")).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SEARCH_UNAVAILABLE"));
        var created = mvc.perform(post("/api/frames").contentType(MediaType.APPLICATION_JSON).content("""
                {"status":"DRAFT","location":{"siteName":"Central"}}
                """)).andExpect(status().isCreated()).andReturn().getResponse();
        String framePath = created.getHeader(HttpHeaders.LOCATION);

        proxy.enable();

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                mvc.perform(get("/actuator/health/search")).andExpect(status().isOk()));
        assertThat(search.search(SearchPort.Criteria.browse(10)).items()).extracting(SearchPort.Summary::siteName)
                .containsExactly("Central");

        replace(framePath, created.getHeader(HttpHeaders.ETAG), "Central Station", 1);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(search.search(SearchPort.Criteria.browse(10)).items()).extracting(SearchPort.Summary::siteName)
                        .containsExactly("Central Station"));
        String currentTag = entityTag(framePath);

        proxy.disable();
        try {
            replace(framePath, currentTag, "Central Interchange", 2);
            replace(framePath, entityTag(framePath), "Central Interchange", 2);
            mvc.perform(get(framePath + "/history")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[0].frameVersion").value(2));
            assertThat(jdbc.queryForList("SELECT frame_version FROM search_outbox", Long.class)).containsExactly(2L);

            byte[] csv;
            try (var input = new ClassPathResource("importing/valid-legacy-rows.csv").getInputStream()) {
                csv = input.readAllBytes();
            }
            var imported = mvc.perform(multipart("/api/imports")
                            .file(new MockMultipartFile("file", "frames.csv", "text/csv", csv)))
                    .andExpect(status().isAccepted()).andReturn().getResponse();
            await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                    mvc.perform(get(imported.getHeader(HttpHeaders.LOCATION))).andExpect(status().isOk())
                            .andExpect(jsonPath("$.status").value("SUCCEEDED")));
        } finally {
            proxy.enable();
        }

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            var items = search.search(SearchPort.Criteria.browse(10)).items();
            assertThat(items).extracting(SearchPort.Summary::frameId)
                    .contains(1_234_925_700L, 2_000_110_255L);
            assertThat(items).extracting(SearchPort.Summary::siteName).contains("Central Interchange");
        });

        var latency = proxy.toxics().latency("slow-frames-search", ToxicDirection.DOWNSTREAM, 4000);
        try {
            long start = System.nanoTime();
            mvc.perform(get("/api/frames")).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("SEARCH_UNAVAILABLE"));
            assertThat(Duration.ofNanos(System.nanoTime() - start))
                    .isBetween(Duration.ofMillis(1700), Duration.ofMillis(3500));
        } finally {
            latency.remove();
        }
    }

    private String entityTag(String framePath) throws Exception {
        return mvc.perform(get(framePath)).andExpect(status().isOk())
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
    }

    private void replace(String framePath, String tag, String name, int version) throws Exception {
        mvc.perform(put(framePath).header(HttpHeaders.IF_MATCH, tag)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"status":"DRAFT","location":{"siteName":"%s"},"format":{},"commercial":{},
                                "externalReferences":[]}
                                """.formatted(name)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(version));
    }
}
