package com.stocknews.ai;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AiMetricsTest {
    private MeterRegistry meters;

    @BeforeEach
    void setUp() {
        meters = new SimpleMeterRegistry();
        AiMetrics.use(meters);
    }

    @AfterEach
    void tearDown() {
        AiMetrics.use(new SimpleMeterRegistry());
    }

    private long requests(String provider, String type, String outcome) {
        var timer = meters.find("folio.ai.request").tag("provider", provider).tag("type", type)
                .tag("outcome", outcome).timer();
        return timer == null ? 0 : timer.count();
    }

    @Test
    void timesARequestWithTheTypeOfTheAnalysisThatAskedIt() {
        AiMetrics.job("stock", () ->
                AiMetrics.request(AiProvider.GEMINI, () -> new SectorAnalysisAnswer("m", "{}"))).run();

        assertEquals(1, requests("GEMINI", "stock", "success"));
        assertEquals(1, meters.get("folio.ai.job").tag("type", "stock").tag("outcome", "answered").timer().count());
    }

    @Test
    void aRequestOutsideAnAnalysisIsTypedOther() {
        AiMetrics.request(AiProvider.GROQ, () -> new SectorAnalysisAnswer("m", "{}"));

        assertEquals(1, requests("GROQ", "other", "success"));
    }

    @Test
    void namesWhyARequestFailedAndCountsTheFallbackToTheNextProvider() {
        AiMetrics.job("sector", () -> {
            assertThrows(AiProviderException.class, () -> AiMetrics.request(AiProvider.GEMINI, () -> {
                throw AiProviderException.rateLimit("slow down", Duration.ofSeconds(5), null);
            }));
            AiMetrics.request(AiProvider.GROQ, () -> new SectorAnalysisAnswer("m", "{}"));
        }).run();

        assertEquals(1, requests("GEMINI", "sector", "rate_limited"));
        assertEquals(1, requests("GROQ", "sector", "success"));
        assertEquals(1, meters.get("folio.ai.fallback").tag("type", "sector").tag("from", "GEMINI")
                .tag("to", "GROQ").counter().count());
    }

    @Test
    void aJobWithNoAnswerIsCountedAsFailed() {
        AiMetrics.job("ipo", () -> assertThrows(AiProviderException.class, () ->
                AiMetrics.request(AiProvider.GEMINI, () -> {
                    throw AiProviderException.unavailable("down", null);
                }))).run();

        assertEquals(1, requests("GEMINI", "ipo", "temporary"));
        assertEquals(1, meters.get("folio.ai.job").tag("type", "ipo").tag("outcome", "failed").timer().count());
    }

    @Test
    void theTypeIsForgottenWhenTheJobEnds() {
        AiMetrics.job("crypto", () -> { }).run();
        AiMetrics.request(AiProvider.GEMINI, () -> new SectorAnalysisAnswer("m", "{}"));

        assertEquals(1, requests("GEMINI", "other", "success"));
    }
}
