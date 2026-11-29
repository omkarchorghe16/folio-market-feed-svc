package com.stocknews.us.finnhub;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.model.FinnhubMarketData;
import com.stocknews.repository.FinnhubMarketDataRepository;
import com.stocknews.service.FinnhubRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FinnhubMarketDataServiceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T06:00:00Z"), ZoneOffset.UTC);

    private final FinnhubMarketDataClient client = mock(FinnhubMarketDataClient.class);
    private final FinnhubMarketDataRepository repository = mock(FinnhubMarketDataRepository.class);
    private FinnhubMarketDataService service;

    @BeforeEach
    void setUp() {
        service = new FinnhubMarketDataService(client, repository, mock(FinnhubRateLimiter.class), CLOCK);
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void fetchesOnlyThePriceUnlessDetailsAreAskedFor() throws IOException {
        when(client.fetchQuote("AAPL")).thenReturn(Optional.of(new ObjectMapper()
                .readTree("{\"c\":358.54,\"d\":2.96,\"dp\":0.83,\"t\":1795813200}")));

        FinnhubMarketData result = service.getMarketData("aapl", false).orElseThrow();

        assertEquals(new BigDecimal("358.54"), result.getPrice());
        verify(client, never()).fetchProfile(anyString());
        verify(client, never()).fetchMetrics(anyString());
    }

    @Test
    void dropsAmountsInAForeignCurrency() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        when(client.fetchQuote("TSM")).thenReturn(Optional.of(mapper.readTree("{\"c\":353.34}")));
        when(client.fetchProfile("TSM")).thenReturn(Optional.of(mapper.readTree(
                "{\"currency\":\"TWD\",\"marketCapitalization\":55624919}")));
        when(client.fetchMetrics("TSM")).thenReturn(Optional.of(mapper.readTree(
                "{\"peTTM\":21.83,\"epsTTM\":98.25,\"52WeekHigh\":2590}")));

        FinnhubMarketData result = service.getMarketData("TSM", true).orElseThrow();

        assertEquals(new BigDecimal("21.83"), result.getPeRatio());
        assertNull(result.getMarketCap());
        assertNull(result.getEps());
        assertNull(result.getWeek52High());
    }

    @Test
    void servesARecentPriceWithoutCallingFinnhub() {
        FinnhubMarketData saved = new FinnhubMarketData();
        saved.touch(LocalDateTime.now(CLOCK).minusMinutes(5));
        when(repository.findBySymbol("AAPL")).thenReturn(Optional.of(saved));

        assertEquals(Optional.of(saved), service.getMarketData("AAPL", false));
        verifyNoInteractions(client);
    }

    @Test
    void makesNoFurtherCallAfterARateLimit() {
        when(client.fetchQuote(anyString()))
                .thenThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Finnhub rate limit reached"));

        assertTrue(service.getMarketData("AAPL", false).isEmpty());
        assertTrue(service.getMarketData("MSFT", false).isEmpty());

        verify(client, times(1)).fetchQuote(anyString());
    }
}
