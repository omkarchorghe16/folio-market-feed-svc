package com.stocknews.marketdata.us.twelvedata;

import com.stocknews.common.config.AppProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class TwelveDataQuoteServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-28T15:00:00Z");
    /** Trimmed from a real answer. */
    private static final String AAPL = """
            {"symbol":"AAPL","name":"Apple","exchange":"NASDAQ","currency":"USD","open":"343.57999","high":"345.82999",
             "low":"342.60001","close":"345.67001","volume":"12929900","previous_close":"342.42999","change":"3.24002",
             "percent_change":"0.94618486","fifty_two_week":{"low":"243.42000","high":"360.82999"}}""";

    private final TwelveDataQuoteRepository repository = mock(TwelveDataQuoteRepository.class);
    private final AppProperties properties = new AppProperties();
    private final Clock clock = mock(Clock.class);
    private MockRestServiceServer server;
    private TwelveDataQuoteService service;

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(NOW);
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        properties.getApis().setTwelveDataKey("test-key");
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        service = new TwelveDataQuoteService(
                new TwelveDataQuoteClient(builder.build(), properties, JsonMapper.builder().build()),
                repository, properties, clock);
    }

    @Test
    @SuppressWarnings("unchecked")
    void savesTheKnownSymbolsOfABatchAndWaitsAMinute() {
        server.expect(requestTo("https://api.twelvedata.com/quote?symbol=AAPL,NOPE,TOR"))
                .andExpect(header("Authorization", "apikey test-key"))
                .andRespond(withSuccess("{\"AAPL\":" + AAPL + ",\"NOPE\":{\"code\":404,\"status\":\"error\"},"
                        + "\"TOR\":{\"close\":\"5\",\"currency\":\"CAD\"}}", MediaType.APPLICATION_JSON));

        service.refresh(List.of("AAPL", "NOPE", "TOR"));

        ArgumentCaptor<List<TwelveDataQuote>> saved = ArgumentCaptor.forClass(List.class);
        verify(repository).saveAll(saved.capture());
        assertEquals(1, saved.getValue().size());
        TwelveDataQuote quote = saved.getValue().getFirst();
        assertEquals(new BigDecimal("345.67001"), quote.getPrice());
        assertEquals(12_929_900L, quote.getVolume());
        assertEquals(new BigDecimal("360.82999"), quote.getWeek52High());
        assertFalse(service.needsFetch(quote));
        assertFalse(service.isReadyForNextCall());
        when(clock.instant()).thenReturn(NOW.plusSeconds(61));
        assertTrue(service.isReadyForNextCall());
    }

    @Test
    void makesNoCallUntilMidnightAfterTheDailyLimit() {
        server.expect(requestTo("https://api.twelvedata.com/quote?symbol=AAPL"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":429,\"message\":\"You have run out of API credits for the day.\"}"));

        service.refresh(List.of("AAPL"));
        service.refresh(List.of("MSFT"));

        server.verify();
        assertFalse(service.isAvailable());
        when(clock.instant()).thenReturn(Instant.parse("2026-12-29T00:00:00Z"));
        assertTrue(service.isAvailable());
        verify(repository, never()).saveAll(any());
    }

    @Test
    void theMinuteLimitDoesNotStopTheDay() {
        server.expect(requestTo("https://api.twelvedata.com/quote?symbol=AAPL"))
                .andRespond(withSuccess("{\"code\":429,\"message\":\"You have run out of API credits for the "
                        + "current minute.\"}", MediaType.APPLICATION_JSON));

        service.refresh(List.of("AAPL"));

        assertTrue(service.isAvailable());
        assertFalse(service.isReadyForNextCall());
    }

    @Test
    void isNotUsedWithoutAKeyAndPausesWhenTheKeyIsRefused() {
        server.expect(requestTo("https://api.twelvedata.com/quote?symbol=AAPL"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":401,\"message\":\"apikey is incorrect\"}"));
        service.refresh(List.of("AAPL"));
        assertFalse(service.isAvailable());

        when(clock.instant()).thenReturn(NOW.plusSeconds(86_400));
        assertTrue(service.isAvailable());
        properties.getApis().setTwelveDataKey(" ");
        assertFalse(service.isAvailable());
    }
}
