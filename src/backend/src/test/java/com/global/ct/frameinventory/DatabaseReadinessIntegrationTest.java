package com.global.ct.frameinventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zaxxer.hikari.HikariDataSource;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.MariaDBContainer;

@SpringBootTest(properties = "spring.application.name=database-readiness-integration-test")
@AutoConfigureMockMvc
class DatabaseReadinessIntegrationTest extends MariaDbIntegrationTest {

    private static final String READINESS = "/actuator/health/readiness";

    @Autowired private MockMvc mvc;
    @Autowired private MariaDBContainer<?> database;
    @Autowired private HikariDataSource pool;

    @Test
    void readinessFailsWithinTheComposeBudgetAndRecoversWithMariaDb() throws Exception {
        mvc.perform(get(READINESS)).andExpect(status().isOk());
        assertThat(pool.getConnectionTimeout()).isEqualTo(30_000);

        var docker = DockerClientFactory.instance().client();
        String containerId = database.getContainerId();
        docker.pauseContainerCmd(containerId).exec();
        try {
            assertTimeoutPreemptively(Duration.ofMillis(3900), () ->
                    mvc.perform(get(READINESS)).andExpect(status().isServiceUnavailable())
                            .andExpect(jsonPath("$.status").value("DOWN")));
            mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        } finally {
            docker.unpauseContainerCmd(containerId).exec();
        }

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                mvc.perform(get(READINESS)).andExpect(status().isOk()));
        mvc.perform(get("/api/meta/options")).andExpect(status().isOk());
    }
}
