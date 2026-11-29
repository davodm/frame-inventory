package com.global.ct.frameinventory.frame.search;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
class OpenSearchTestConfiguration {

    @Bean
    GenericContainer<?> openSearchContainer() {
        return openSearch();
    }

    static GenericContainer<?> openSearch() {
        return new GenericContainer<>(DockerImageName.parse("opensearchproject/opensearch:2.18.0"))
                .withEnv("discovery.type", "single-node")
                .withEnv("DISABLE_SECURITY_PLUGIN", "true")
                .withEnv("DISABLE_INSTALL_DEMO_CONFIG", "true")
                .withEnv("OPENSEARCH_JAVA_OPTS", "-Xms384m -Xmx384m")
                .withExposedPorts(9200)
                .waitingFor(Wait.forHttp("/_cluster/health?wait_for_status=yellow"));
    }

    @Bean
    DynamicPropertyRegistrar openSearchEndpoint(GenericContainer<?> openSearchContainer) {
        return registry -> registry.add("app.search.url", () ->
                "http://%s:%d".formatted(openSearchContainer.getHost(), openSearchContainer.getMappedPort(9200)));
    }
}
