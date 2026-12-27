package com.stocknews.marketdata.us.market;

import com.stocknews.marketdata.BackgroundRefresher;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketData;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataService;
import com.stocknews.marketdata.us.fmp.FmpProfileService;
import com.stocknews.marketdata.us.twelvedata.TwelveDataQuoteService;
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
 * Refreshes US market data in the background: Finnhub prices first, then FMP profiles, then Finnhub ratios, then the
 * reserve providers for what is still missing. Finnhub work waits while Finnhub is paused after a limit; the other lanes,
 * the reserve included, go on meanwhile.
 */
@Service
public class UsMarketRefreshService {
    static final Duration RETRY_AFTER = Duration.ofMinutes(15);
    private static final String PRICE = "price";
    private static final String PROFILE = "profile";
    private static final String RATIOS = "ratios";
    private static final String RESERVE_QUOTE = "reserve-quote";
    private static final String RESERVE_OVERVIEW = "reserve-overview";
    /** Reserve calls are scarce, so a symbol the provider does not know is not asked for again soon. */
    private static final Duration RESERVE_QUOTE_RETRY = Duration.ofHours(6);
    private static final Duration RESERVE_OVERVIEW_RETRY = Duration.ofDays(1);
    /** FMP profiles fetched before looking for newly requested prices again. */
    private static final int PROFILE_BATCH = 10;

    private final FinnhubMarketDataService finnhubService;
    private final FmpProfileService fmpProfileService;
    private final UsReserveService reserveService;
    private final BackgroundRefresher refresher;

    @Autowired
    public UsMarketRefreshService(FinnhubMarketDataService finnhubService, FmpProfileService fmpProfileService,
                                  UsReserveService reserveService) {
        this(finnhubService, fmpProfileService, reserveService, Executors.newSingleThreadScheduledExecutor(), Clock.systemUTC());
    }

    UsMarketRefreshService(FinnhubMarketDataService finnhubService, FmpProfileService fmpProfileService,
                           UsReserveService reserveService, ScheduledExecutorService executor, Clock clock) {
        this.finnhubService = finnhubService;
        this.fmpProfileService = fmpProfileService;
        this.reserveService = reserveService;
        this.refresher = new BackgroundRefresher(List.of(
                new Lane(PRICE, 1, RETRY_AFTER, this::isFinnhubAvailable,
                        symbols -> fetchFromFinnhub(symbols.getFirst(), false)),
                new Lane(PROFILE, PROFILE_BATCH, RETRY_AFTER, () -> true, this::fetchProfiles),
                new Lane(RATIOS, 1, RETRY_AFTER, this::isFinnhubAvailable,
                        symbols -> fetchFromFinnhub(symbols.getFirst(), true)),
                new Lane(RESERVE_QUOTE, TwelveDataQuoteService.BATCH, RESERVE_QUOTE_RETRY,
                        reserveService::isReadyForQuotes, this::fetchReserveQuotes),
                new Lane(RESERVE_OVERVIEW, 1, RESERVE_OVERVIEW_RETRY, () -> true, this::fetchReserveOverview)),
                executor, clock);
    }

    /** Queues what is stale, ahead of anything already waiting. Returns at once. */
    public void request(Collection<String> stalePrices, Collection<String> staleRatios,
                        Collection<String> staleProfiles, Collection<String> reserveQuotes,
                        Collection<String> reserveOverviews) {
        refresher.request(Map.of(PRICE, stalePrices, RATIOS, staleRatios, PROFILE, staleProfiles,
                RESERVE_QUOTE, reserveQuotes, RESERVE_OVERVIEW, reserveOverviews));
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

    private Map<String, List<String>> fetchReserveQuotes(List<String> symbols) {
        reserveService.refreshQuotes(symbols);
        return Map.of();
    }

    private Map<String, List<String>> fetchReserveOverview(List<String> symbols) {
        reserveService.refreshOverview(symbols.getFirst());
        return Map.of();
    }

    private Map<String, List<String>> fetchProfiles(List<String> symbols) {
        fmpProfileService.getProfiles(symbols);
        return Map.of();
    }
}
