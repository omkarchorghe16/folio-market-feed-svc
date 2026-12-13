package com.stocknews.marketdata.us.market;

import com.stocknews.marketdata.BackgroundRefresher;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketData;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataService;
import com.stocknews.marketdata.us.fmp.FmpProfileService;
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
 * Refreshes US market data in the background: Finnhub prices first, then FMP profiles, then Finnhub ratios. Finnhub
 * work waits while Finnhub is paused after a limit.
 */
@Service
public class UsMarketRefreshService {
    static final Duration RETRY_AFTER = Duration.ofMinutes(15);
    private static final String PRICE = "price";
    private static final String PROFILE = "profile";
    private static final String RATIOS = "ratios";
    /** FMP profiles fetched before looking for newly requested prices again. */
    private static final int PROFILE_BATCH = 10;

    private final FinnhubMarketDataService finnhubService;
    private final FmpProfileService fmpProfileService;
    private final BackgroundRefresher refresher;

    @Autowired
    public UsMarketRefreshService(FinnhubMarketDataService finnhubService, FmpProfileService fmpProfileService) {
        this(finnhubService, fmpProfileService, Executors.newSingleThreadScheduledExecutor(), Clock.systemUTC());
    }

    UsMarketRefreshService(FinnhubMarketDataService finnhubService, FmpProfileService fmpProfileService,
                           ScheduledExecutorService executor, Clock clock) {
        this.finnhubService = finnhubService;
        this.fmpProfileService = fmpProfileService;
        this.refresher = new BackgroundRefresher(List.of(
                new Lane(PRICE, 1, RETRY_AFTER, this::isFinnhubAvailable,
                        symbols -> fetchFromFinnhub(symbols.getFirst(), false)),
                new Lane(PROFILE, PROFILE_BATCH, RETRY_AFTER, () -> true, this::fetchProfiles),
                new Lane(RATIOS, 1, RETRY_AFTER, this::isFinnhubAvailable,
                        symbols -> fetchFromFinnhub(symbols.getFirst(), true))), executor, clock);
    }

    /** Queues what is stale, ahead of anything already waiting. Returns at once. */
    public void request(Collection<String> stalePrices, Collection<String> staleRatios,
                        Collection<String> staleProfiles) {
        refresher.request(Map.of(PRICE, stalePrices, RATIOS, staleRatios, PROFILE, staleProfiles));
    }

    /** Which of the symbols are still waiting or being refreshed. */
    public List<String> pending(Collection<String> symbols) {
        return refresher.pending(symbols);
    }

    @PreDestroy
    void shutDown() {
        refresher.shutDown();
    }

    private boolean isFinnhubAvailable() {
        return !finnhubService.isPaused();
    }

    private Map<String, List<String>> fetchFromFinnhub(String symbol, boolean withRatios) {
        boolean hasPrice = finnhubService.getMarketData(symbol, withRatios)
                .map(FinnhubMarketData::getPrice)
                .isPresent();
        // Without a Finnhub price, FMP is the only other source.
        return hasPrice ? Map.of() : Map.of(PROFILE, List.of(symbol));
    }

    private Map<String, List<String>> fetchProfiles(List<String> symbols) {
        fmpProfileService.getProfiles(symbols);
        return Map.of();
    }
}
