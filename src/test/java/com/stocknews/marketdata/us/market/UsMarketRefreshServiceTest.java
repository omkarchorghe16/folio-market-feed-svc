package com.stocknews.marketdata.us.market;

import com.stocknews.marketdata.us.finnhub.FinnhubMarketData;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataService;
import com.stocknews.marketdata.us.fmp.FmpProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UsMarketRefreshServiceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T06:00:00Z"), ZoneOffset.UTC);

    private final FinnhubMarketDataService finnhub = mock(FinnhubMarketDataService.class);
    private final FmpProfileService fmp = mock(FmpProfileService.class);
    private final UsReserveService reserve = mock(UsReserveService.class);
    private final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
    private final UsMarketRefreshService service = new UsMarketRefreshService(finnhub, fmp, reserve, executor, CLOCK);

    @BeforeEach
    void setUp() {
        FinnhubMarketData priced = new FinnhubMarketData();
        priced.setPrice(BigDecimal.TEN);
        when(finnhub.getMarketData(anyString(), anyBoolean())).thenReturn(Optional.of(priced));
    }

    @Test
    void refreshesPricesThenProfilesThenRatios() {
        service.request(List.of("AAPL", "MSFT"), List.of("AAPL"), List.of("AAPL"), List.of(), List.of());
        assertEquals(List.of("AAPL", "MSFT"), service.pending(List.of("AAPL", "MSFT", "TSLA")));

        runWorker();

        InOrder order = inOrder(finnhub, fmp);
        order.verify(finnhub).getMarketData("AAPL", false);
        order.verify(finnhub).getMarketData("MSFT", false);
        order.verify(fmp).getProfiles(List.of("AAPL"));
        order.verify(finnhub).getMarketData("AAPL", true);
        assertEquals(List.of(), service.pending(List.of("AAPL", "MSFT")));
    }

    @Test
    void refreshesTheLatestRequestFirst() {
        service.request(List.of("AAPL", "MSFT"), List.of(), List.of(), List.of(), List.of());
        service.request(List.of("TSLA", "MSFT"), List.of(), List.of(), List.of(), List.of());

        runWorker();

        InOrder order = inOrder(finnhub);
        order.verify(finnhub).getMarketData("TSLA", false);
        order.verify(finnhub).getMarketData("MSFT", false);
        order.verify(finnhub).getMarketData("AAPL", false);
    }

    @Test
    void asksFmpWhenFinnhubHasNoPrice() {
        when(finnhub.getMarketData("ODD", false)).thenReturn(Optional.empty());
        service.request(List.of("ODD"), List.of(), List.of(), List.of(), List.of());

        runWorker();

        verify(fmp).getProfiles(List.of("ODD"));
    }

    @Test
    void doesNotRetryASymbolStraightAway() {
        service.request(List.of("AAPL"), List.of(), List.of(), List.of(), List.of());
        runWorker();

        service.request(List.of("AAPL"), List.of(), List.of(), List.of(), List.of());

        assertEquals(List.of(), service.pending(List.of("AAPL")));
        verify(finnhub, times(1)).getMarketData("AAPL", false);
    }

    @Test
    void waitsWithoutCallingFinnhubWhileItIsPaused() {
        when(finnhub.isPaused()).thenReturn(true);
        service.request(List.of("AAPL"), List.of(), List.of(), List.of(), List.of());

        runWorker();

        verify(finnhub, never()).getMarketData(anyString(), anyBoolean());
        verify(executor).schedule(any(Runnable.class), anyLong(), any(TimeUnit.class));
        assertEquals(List.of("AAPL"), service.pending(List.of("AAPL")));
    }

    @Test
    void asksTheReserveLastAndAlsoWhileFinnhubIsPaused() {
        when(finnhub.isPaused()).thenReturn(true);
        when(reserve.isReadyForQuotes()).thenReturn(true);
        service.request(List.of("AAPL"), List.of(), List.of("AAPL"), List.of("AAPL", "SPY"), List.of("AAPL"));

        runWorker();

        InOrder order = inOrder(fmp, reserve);
        order.verify(fmp).getProfiles(List.of("AAPL"));
        order.verify(reserve).refreshQuotes(List.of("AAPL", "SPY"));
        order.verify(reserve).refreshOverview("AAPL");
        verify(finnhub, never()).getMarketData(anyString(), anyBoolean());
    }

    private void runWorker() {
        ArgumentCaptor<Runnable> work = ArgumentCaptor.forClass(Runnable.class);
        verify(executor).execute(work.capture());
        work.getValue().run();
    }
}
