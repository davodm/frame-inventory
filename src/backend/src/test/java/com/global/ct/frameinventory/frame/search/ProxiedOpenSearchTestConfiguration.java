package com.global.ct.frameinventory.frame.search;

import eu.rekawek.toxiproxy.Proxy;
import eu.rekawek.toxiproxy.ToxiproxyClient;
import java.io.IOException;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.ToxiproxyContainer;

@TestConfiguration(proxyBeanMethods = false)
class ProxiedOpenSearchTestConfiguration {

    @Bean
    Network searchNetwork() {
        return Network.newNetwork();
    }

    @Bean
    GenericContainer<?> openSearchContainer(Network searchNetwork) {
        return OpenSearchTestConfiguration.openSearch().withNetwork(searchNetwork).withNetworkAliases("search");
    }

    @Bean
    ToxiproxyContainer toxiproxy(Network searchNetwork) {
        return new ToxiproxyContainer("ghcr.io/shopify/toxiproxy:2.5.0").withNetwork(searchNetwork);
    }

    @Bean
    Proxy openSearchProxy(ToxiproxyContainer toxiproxy, GenericContainer<?> openSearchContainer) throws IOException {
        var proxy = new ToxiproxyClient(toxiproxy.getHost(), toxiproxy.getControlPort())
                .createProxy("search", "0.0.0.0:8666", "search:9200");
        proxy.disable();
        return proxy;
    }

    @Bean
    DynamicPropertyRegistrar openSearchEndpoint(ToxiproxyContainer toxiproxy, Proxy openSearchProxy) {
        return registry -> registry.add("app.search.url", () ->
                "http://%s:%d".formatted(toxiproxy.getHost(), toxiproxy.getMappedPort(8666)));
    }
}
