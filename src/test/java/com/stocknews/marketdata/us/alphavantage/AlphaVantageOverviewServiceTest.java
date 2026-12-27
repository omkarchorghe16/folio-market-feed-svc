package com.stocknews.marketdata.us.alphavantage;

import com.stocknews.common.config.AppProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AlphaVantageOverviewServiceTest {
    private final AlphaVantageOverviewClient client = mock(AlphaVantageOverviewClient.class);
    private final AlphaVantageApiCallRepository calls = mock(AlphaVantageApiCallRepository.class);
    private final AppProperties properties = new AppProperties();
    private final AlphaVantageOverviewService service = new AlphaVantageOverviewService(client,
            mock(AlphaVantageOverviewRepository.class), calls, properties);

    @BeforeEach
    void setUp() {
        properties.getApis().setAlphaVantageKey("test-key");
    }

    @Test
    void countsEachCallAndStopsAtTheDailyLimit() {
        when(client.fetchOverviews(List.of("IBM"))).thenReturn(List.of());
        service.refreshReserve("IBM");
        verify(calls).saveAndFlush(any());

        when(calls.countByCalledAtAfter(any())).thenReturn(25L);
        service.refreshReserve("AAPL");

        assertFalse(service.isAvailable());
        verify(client, never()).fetchOverviews(List.of("AAPL"));
    }

    @Test
    void makesNoSecondCallAfterALimitAnswer() {
        when(client.fetchOverviews(anyList()))
                .thenThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "limit"));

        service.refreshReserve("IBM");
        service.refreshReserve("AAPL");

        verify(client, times(1)).fetchOverviews(anyList());
    }

    @Test
    void anUnknownSymbolDoesNotStopTheOthers() {
        when(client.fetchOverviews(anyList()))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "no overview"));

        service.refreshReserve("NOPE");

        assertTrue(service.isAvailable());
    }

    @Test
    void reusesAnOverviewForAMonth() {
        AlphaVantageOverview saved = new AlphaVantageOverview();
        saved.setUpdatedAt(LocalDateTime.now().minusDays(29));
        assertFalse(service.needsFetch(saved));
        saved.setUpdatedAt(LocalDateTime.now().minusDays(31));
        assertTrue(service.needsFetch(saved));
    }
}
