package com.stocknews.ipo;

import com.stocknews.marketdata.india.upstox.UpstoxIpoClient;
import com.stocknews.marketdata.india.upstox.UpstoxMarketDataClient;
import com.stocknews.marketdata.us.finnhub.FinnhubIpoClient;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataClient;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IpoServiceTest {
    private final FinnhubIpoClient finnhubIpoClient = mock(FinnhubIpoClient.class);
    private final FinnhubMarketDataClient finnhubMarketDataClient = mock(FinnhubMarketDataClient.class);
    private final UpstoxIpoClient upstoxIpoClient = mock(UpstoxIpoClient.class);
    private final UpstoxMarketDataClient upstoxMarketDataClient = mock(UpstoxMarketDataClient.class);
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-06T10:00:00Z"));
    private IpoService service;

    @BeforeEach
    void setUp() {
        Clock clock = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return now.get(); }
        };
        service = new IpoService(finnhubIpoClient, finnhubMarketDataClient, upstoxIpoClient, upstoxMarketDataClient,
                new IpoProperties(), clock);
    }

    private static IpoListing listing(String id) {
        return new IpoListing("US", id, id, id, "priced", null, null, null, LocalDate.of(2026, 12, 2), null,
                null, null, null, null, "USD", null, null);
    }

    @Test
    void usesTheConfiguredWindowAndReusesTheAnswerUntilItExpires() {
        when(finnhubIpoClient.fetchCalendar(any(), any())).thenReturn(List.of(listing("RACV")));

        service.listUsIpos(null, null);
        service.listUsIpos(null, null);
        verify(finnhubIpoClient, times(1)).fetchCalendar(LocalDate.of(2026, 10, 22), LocalDate.of(2027, 4, 5));

        now.set(now.get().plusSeconds(16 * 60));
        service.listUsIpos(null, null);
        verify(finnhubIpoClient, times(2)).fetchCalendar(any(), any());
    }

    @Test
    void keepsAtMostFiveHundredAnswersSoManyDetailsCannotGrowTheCacheWithoutEnd() throws Exception {
        when(upstoxIpoClient.fetchIpos(any(), any(), anyInt())).thenReturn(List.of(listing("A")));
        for (int i = 0; i < 700; i++) {
            service.listIndiaIpos("open", "type" + i);
        }
        // Caffeine trims in the background shortly after a write.
        java.lang.reflect.Field field = IpoService.class.getDeclaredField("cache");
        field.setAccessible(true);
        com.github.benmanes.caffeine.cache.Cache<?, ?> cache = (com.github.benmanes.caffeine.cache.Cache<?, ?>) field.get(service);
        cache.cleanUp();

        assertTrue(cache.estimatedSize() <= 500, "kept " + cache.estimatedSize());
    }

    @Test
    void doesNotCacheAFailure() {
        when(upstoxIpoClient.fetchIpos(eq("open"), any(), anyInt()))
                .thenThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS))
                .thenReturn(List.of(listing("A")));

        assertThrows(ResponseStatusException.class, () -> service.listIndiaIpos("open", null));
        assertEquals(1, service.listIndiaIpos("open", null).size());
    }

    @Test
    void rejectsABackwardsOrTooLongRange() {
        LocalDate day = LocalDate.of(2026, 12, 1);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.listUsIpos(day, day.minusDays(1))).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.listUsIpos(day, day.plusDays(400))).getStatusCode());
    }

    @Test
    void buildsAUsDetailFromTheProfileAndTheQuote() throws Exception {
        ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults().build();
        when(finnhubMarketDataClient.fetchProfile("RACV")).thenReturn(Optional.of(mapper.readTree(
                "{\"name\":\"Research Alliance Corp V\",\"weburl\":\"https://example.test\",\"ipo\":\"2026-12-02\","
                        + "\"marketCapitalization\":62.5,\"finnhubIndustry\":\"Financial Services\"}")));
        when(finnhubMarketDataClient.fetchQuote("RACV")).thenReturn(Optional.of(mapper.readTree(
                "{\"c\":10.37,\"d\":-0.12,\"dp\":-1.14,\"pc\":10.49}")));

        var detail = service.getUsIpoDetail("racv").orElseThrow();

        assertEquals("Research Alliance Corp V", detail.name());
        assertEquals(LocalDate.of(2026, 12, 2), detail.ipoDate());
        assertEquals(new BigDecimal("10.37"), detail.currentPrice());
    }

    @Test
    void hasNoUsDetailWhenFinnhubKnowsNothing() {
        when(finnhubMarketDataClient.fetchProfile("NONE")).thenReturn(Optional.empty());
        when(finnhubMarketDataClient.fetchQuote("NONE")).thenReturn(Optional.empty());

        assertTrue(service.getUsIpoDetail("NONE").isEmpty());
    }

    @Test
    void addsTheLatestPriceToAListedIpoAndSurvivesItsFailure() {
        IpoListing listed = new IpoListing("India", "foodlink-ipo", "FOODLINK", "Foodlink", "listed", null, null,
                "regular", LocalDate.of(2026, 11, 26), LocalDate.of(2026, 11, 30), null, null, null, null, "INR",
                null, null);
        IndiaIpoDetail detail = new IndiaIpoDetail(listed, 78, 78, null, null, null, null, null, null, null, null,
                null, null, List.of(), null);
        when(upstoxIpoClient.fetchIpo("foodlink-ipo")).thenReturn(detail);
        UpstoxMarketDataClient.UpstoxQuote quote = new UpstoxMarketDataClient.UpstoxQuote("FOODLINK", "NSE", null,
                null, null, new BigDecimal("201.5"), null, null, null, null, null, null, null, null, null, null);
        when(upstoxMarketDataClient.fetchQuotes(List.of("FOODLINK"), "NSE")).thenReturn(List.of(quote));

        assertEquals(new BigDecimal("201.5"), service.getIndiaIpoDetail("foodlink-ipo").currentPrice());

        now.set(now.get().plusSeconds(16 * 60));
        when(upstoxMarketDataClient.fetchQuotes(any(), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS));
        assertNull(service.getIndiaIpoDetail("foodlink-ipo").currentPrice());
    }
}
