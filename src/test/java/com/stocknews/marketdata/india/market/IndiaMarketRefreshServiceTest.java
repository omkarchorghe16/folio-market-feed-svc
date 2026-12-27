package com.stocknews.marketdata.india.market;

import com.stocknews.marketdata.india.nse.NseDailyStatsService;
import com.stocknews.marketdata.india.tapetide.TapetideStockService;
import com.stocknews.marketdata.india.upstox.UpstoxFundamentalsService;
import com.stocknews.marketdata.india.upstox.UpstoxMarketDataService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class IndiaMarketRefreshServiceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T06:00:00Z"), ZoneOffset.UTC);

    private final UpstoxMarketDataService quotes = mock(UpstoxMarketDataService.class);
    private final TapetideStockService tapetide = mock(TapetideStockService.class);
    private final UpstoxFundamentalsService fundamentals = mock(UpstoxFundamentalsService.class);
    private final NseDailyStatsService daily = mock(NseDailyStatsService.class);
    private final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
    private final IndiaMarketRefreshService service =
            new IndiaMarketRefreshService(quotes, tapetide, fundamentals, daily, executor, CLOCK);

    @Test
    void asksForAllQuotesAtOnceThenProfilesThenRatios() {
        service.request(List.of("TCS", "INFY"), List.of("TCS", "INFY"), List.of("TCS"), List.of("TCS"));
        ArgumentCaptor<Runnable> work = ArgumentCaptor.forClass(Runnable.class);
        verify(executor).execute(work.capture());

        work.getValue().run();

        InOrder order = inOrder(quotes, daily, tapetide, fundamentals);
        order.verify(quotes).refreshQuotes(List.of("TCS", "INFY"));
        order.verify(daily).refresh();
        order.verify(tapetide).getProfile("TCS", List.of("ratings", "peers"));
        order.verify(fundamentals).getFundamentals("TCS");
        assertEquals(List.of(), service.pending(List.of("TCS", "INFY")));
    }
}
