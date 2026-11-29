package com.stocknews.india.upstox;

import com.stocknews.config.UpstoxProperties;
import com.stocknews.india.upstox.UpstoxFundamentalsClient.KeyRatios;
import com.stocknews.india.upstox.UpstoxInstrumentRegistry.Instrument;
import com.stocknews.model.UpstoxStockFundamentals;
import com.stocknews.repository.UpstoxStockFundamentalsRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UpstoxFundamentalsServiceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T06:00:00Z"), ZoneOffset.UTC);

    private final UpstoxFundamentalsClient client = mock(UpstoxFundamentalsClient.class);
    private final UpstoxInstrumentRegistry registry = mock(UpstoxInstrumentRegistry.class);
    private final UpstoxStockFundamentalsRepository repository = mock(UpstoxStockFundamentalsRepository.class);
    private UpstoxFundamentalsService service;

    @BeforeEach
    void setUp() {
        service = new UpstoxFundamentalsService(client, registry, repository, new UpstoxProperties(), CLOCK);
        listed("RELIANCE", "INE002A01018");
        listed("TCS", "INE467B01029");
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void fetchesAndSavesRatios() {
        when(client.fetchKeyRatios("INE002A01018"))
                .thenReturn(Optional.of(new KeyRatios(Map.of("P/E", new BigDecimal("19.53")))));
        when(client.fetchProfile("INE002A01018")).thenReturn(Optional.empty());

        UpstoxStockFundamentals result = service.getFundamentals("reliance").orElseThrow();

        assertEquals(new BigDecimal("19.53"), result.getPeRatio());
        assertEquals("RELIANCE", result.getSymbol());
    }

    @Test
    void servesAFreshRowWithoutCallingUpstox() {
        UpstoxStockFundamentals saved = new UpstoxStockFundamentals();
        saved.touch(LocalDateTime.now(CLOCK).minusHours(1));
        when(repository.findBySymbol("RELIANCE")).thenReturn(Optional.of(saved));

        assertEquals(Optional.of(saved), service.getFundamentals("RELIANCE"));
        verifyNoInteractions(client);
    }

    @Test
    void makesNoFurtherCallAfterARateLimit() {
        when(client.fetchKeyRatios(anyString()))
                .thenThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Upstox rate limit reached"));

        assertTrue(service.getFundamentals("RELIANCE").isEmpty());
        assertTrue(service.getFundamentals("TCS").isEmpty());

        verify(client, times(1)).fetchKeyRatios(anyString());
        verify(client, never()).fetchProfile(anyString());
    }

    @Test
    void doesNotCallUpstoxForAnEtf() {
        listed("MODEFENCE", "INF247L01AB1");

        assertTrue(service.getFundamentals("MODEFENCE").isEmpty());
        verifyNoInteractions(client);
    }

    private void listed(String symbol, String isin) {
        when(registry.find("NSE", symbol))
                .thenReturn(Optional.of(new Instrument(symbol, symbol, "NSE", isin, "NSE_EQ|" + isin)));
    }
}
