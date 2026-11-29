package com.global.ct.frameinventory.frame.search;

import java.io.IOException;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.HealthStatus;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

@Component("opensearch")
class OpenSearchHealthIndicator implements HealthIndicator {

    private final OpenSearchFrameIndex index;
    private final OpenSearchClient client;

    OpenSearchHealthIndicator(OpenSearchFrameIndex index, OpenSearchClient client) {
        this.index = index;
        this.client = client;
    }

    @Override
    public Health health() {
        try {
            String active = index.activeIndex();
            if (active != null && client.cluster().health(request -> request.index(active)).status()
                    != HealthStatus.Red) {
                return Health.up().build();
            }
        } catch (IOException | OpenSearchException exception) {
            return Health.down().build();
        }
        return Health.outOfService().build();
    }
}
