package com.stocknews.common.resilience;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * One circuit breaker per provider host, created on first use. The name is the host only (never a URL, which can hold
 * a key), so the metrics {@code resilience4j_circuitbreaker_*} have as many series as there are providers.
 */
@Component
public class ProviderResilience {
    private final CircuitBreakerRegistry breakers;
    private final ResilienceProperties properties;

    public ProviderResilience(ResilienceProperties properties, MeterRegistry meters) {
        this.properties = properties;
        this.breakers = CircuitBreakerRegistry.of(CircuitBreakerConfig.custom()
                .failureRateThreshold(properties.getFailureRatePercent())
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(properties.getWindowSize())
                .minimumNumberOfCalls(properties.getMinimumCalls())
                .waitDurationInOpenState(Duration.ofSeconds(properties.getOpenSeconds()))
                .permittedNumberOfCallsInHalfOpenState(2)
                .build());
        TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(breakers).bindTo(meters);
    }

    public CircuitBreaker breakerFor(String host) {
        return breakers.circuitBreaker(host);
    }

    public ResilienceProperties properties() {
        return properties;
    }
}
