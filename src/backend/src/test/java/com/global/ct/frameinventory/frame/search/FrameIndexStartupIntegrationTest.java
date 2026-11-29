package com.global.ct.frameinventory.frame.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.global.ct.frameinventory.MariaDbIntegrationTest;
import eu.rekawek.toxiproxy.Proxy;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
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

    @Test
    void backendStartsAndPublishesItsFirstIndexWhenOpenSearchRecovers() throws Exception {
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/search")).andExpect(status().isServiceUnavailable());
        mvc.perform(post("/api/frames").contentType(MediaType.APPLICATION_JSON).content("""
                {"status":"DRAFT","location":{"siteName":"Central"}}
                """)).andExpect(status().isCreated());

        proxy.enable();

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                mvc.perform(get("/actuator/health/search")).andExpect(status().isOk()));
        assertThat(search.browse(10)).extracting(SearchPort.Summary::siteName).containsExactly("Central");
    }
}
