package com.stocknews.marketdata.us.finnhub;

import io.github.resilience4j.micrometer.tagged.TaggedRateLimiterMetrics;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Keeps Finnhub calls at least 1.1 seconds apart, to stay under the free plan's 60 calls a minute. A caller waits for its
 * turn (up to {@value #LONGEST_WAIT_MINUTES} minutes); waiters are served one at a time. Waits and refused calls are
 * reported as {@code resilience4j_ratelimiter_*} with the name {@code finnhub}.
 */
@Component
@Slf4j
public class FinnhubRateLimiter {
    private static final int LONGEST_WAIT_MINUTES = 5;
    private final RateLimiter limiter;

    public FinnhubRateLimiter(MeterRegistry meters) {
        RateLimiterRegistry registry = RateLimiterRegistry.of(RateLimiterConfig.custom()
                // Slightly over a second, to stay under the plan's limit.
                .limitForPeriod(1)
                .limitRefreshPeriod(Duration.ofMillis(1100))
                .timeoutDuration(Duration.ofMinutes(LONGEST_WAIT_MINUTES))
                .build());
        this.limiter = registry.rateLimiter("finnhub");
        TaggedRateLimiterMetrics.ofRateLimiterRegistry(registry).bindTo(meters);
    }

    /** Returns when this caller may call Finnhub. */
    public void awaitNextCall() {
        if (!limiter.acquirePermission()) {
            // Not granted: interrupted, or no turn within the longest wait.
            log.error("Finnhub rate limit wait ended without a turn: interrupted={}", Thread.currentThread().isInterrupted());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Interrupted while waiting for Finnhub rate limit");
        }
    }
}
