package com.stocknews.marketdata.us.finnhub;

import static org.junit.jupiter.api.Assertions.assertTrue;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class FinnhubRateLimiterTest {

    @Test
    void callsAreAtLeastAboutASecondApart() {
        FinnhubRateLimiter limiter = new FinnhubRateLimiter(new SimpleMeterRegistry());

        long start = System.nanoTime();
        limiter.awaitNextCall();
        long firstDone = System.nanoTime();
        limiter.awaitNextCall();
        limiter.awaitNextCall();
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertTrue((firstDone - start) / 1_000_000 < 500, "the first call goes at once");
        // Three calls need two gaps of 1.1 seconds; allow a little for the refresh clock.
        assertTrue(millis >= 2000, "took only " + millis + " ms");
    }
}
