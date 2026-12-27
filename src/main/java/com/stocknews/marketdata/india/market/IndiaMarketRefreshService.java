package com.stocknews.marketdata.india.market;

import com.stocknews.marketdata.BackgroundRefresher;
import com.stocknews.marketdata.india.nse.NseDailyStatsService;
import com.stocknews.marketdata.india.tapetide.TapetideStockService;
import com.stocknews.marketdata.india.upstox.UpstoxFundamentalsService;
import com.stocknews.marketdata.india.upstox.UpstoxMarketDataService;
import com.stocknews.marketdata.BackgroundRefresher.Lane;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * Refreshes India market data in the background: Upstox quotes first (many symbols per call), then NSE's
 * daily files (every symbol at once), then Tapetide profiles, then Upstox fundamentals. Each provider service pauses itself after a limit and then answers from saved rows
 * without calling, so no work is held back here.
 */
@Service
public class IndiaMarketRefreshService {
    static final Duration QUOTE_RETRY_AFTER = Duration.ofSeconds(50);
    static final Duration DATA_RETRY_AFTER = Duration.ofMinutes(15);
    /** What the India page shows from a Tapetide profile. */
    static final List<String> PROFILE_SECTIONS = List.of("ratings", "peers");
    private static final String QUOTES = "quotes";
    private static final String DAILY = "daily";
    private static final String PROFILE = "profile";
    private static final String FUNDAMENTALS = "fundamentals";
    /** Upstox allows up to 500 instruments in one quote call. */
    private static final int QUOTE_BATCH = 500;

    private final UpstoxMarketDataService quoteService;
    private final TapetideStockService tapetideService;
    private final UpstoxFundamentalsService fundamentalsService;
    private final NseDailyStatsService dailyStatsService;
    private final BackgroundRefresher refresher;

    @Autowired
    public IndiaMarketRefreshService(UpstoxMarketDataService quoteService, TapetideStockService tapetideService,
                                     UpstoxFundamentalsService fundamentalsService,
                                     NseDailyStatsService dailyStatsService) {
        this(quoteService, tapetideService, fundamentalsService, dailyStatsService,
                Executors.newSingleThreadScheduledExecutor(), Clock.systemUTC());
    }

    IndiaMarketRefreshService(UpstoxMarketDataService quoteService, TapetideStockService tapetideService,
                              UpstoxFundamentalsService fundamentalsService, NseDailyStatsService dailyStatsService,
                              ScheduledExecutorService executor, Clock clock) {
        this.quoteService = quoteService;
        this.tapetideService = tapetideService;
        this.fundamentalsService = fundamentalsService;
        this.dailyStatsService = dailyStatsService;
        this.refresher = new BackgroundRefresher(List.of(
                new Lane(QUOTES, QUOTE_BATCH, QUOTE_RETRY_AFTER, () -> true, this::fetchQuotes),
                new Lane(DAILY, QUOTE_BATCH, DATA_RETRY_AFTER, () -> true, this::fetchDaily),
                new Lane(PROFILE, 1, DATA_RETRY_AFTER, () -> true, this::fetchProfile),
                new Lane(FUNDAMENTALS, 1, DATA_RETRY_AFTER, () -> true, this::fetchFundamentals)), executor, clock);
    }

    /** Queues what is stale, ahead of anything already waiting. Returns at once. */
    public void request(Collection<String> staleQuotes, Collection<String> missingDaily,
                        Collection<String> staleProfiles, Collection<String> staleFundamentals) {
        refresher.request(Map.of(QUOTES, staleQuotes, DAILY, missingDaily, PROFILE, staleProfiles,
                FUNDAMENTALS, staleFundamentals));
    }

    /** Which of the symbols are still waiting or being refreshed. */
    public List<String> pending(Collection<String> symbols) {
        return refresher.pending(symbols);
    }

    @PreDestroy
    void shutDown() {
        refresher.shutDown();
    }

    private Map<String, List<String>> fetchQuotes(List<String> symbols) {
        quoteService.refreshQuotes(symbols);
        return Map.of();
    }

    private Map<String, List<String>> fetchDaily(List<String> symbols) {
        dailyStatsService.refresh();
        return Map.of();
    }

    private Map<String, List<String>> fetchProfile(List<String> symbols) {
        tapetideService.getProfile(symbols.getFirst(), PROFILE_SECTIONS);
        return Map.of();
    }

    private Map<String, List<String>> fetchFundamentals(List<String> symbols) {
        fundamentalsService.getFundamentals(symbols.getFirst());
        return Map.of();
    }
}
