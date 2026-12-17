package com.stocknews.common.config;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ClientMetricsTagTest {

    @Test
    void neverTagsProviderMetricsWithTheRequestUrl() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        registry.config().meterFilter(RestClientConfig.clientUriTagFilter());

        registry.timer("http.client.requests", "client.name", "hooks.slack.com", "uri", "/services/secret");
        registry.timer("http.server.requests", "uri", "/api/market");

        assertThat(registry.get("http.client.requests").timer().getId().getTag("uri")).isNull();
        assertThat(registry.get("http.client.requests").timer().getId().getTag("client.name"))
                .isEqualTo("hooks.slack.com");
        assertThat(registry.get("http.server.requests").timer().getId().getTag("uri")).isEqualTo("/api/market");
    }
}
