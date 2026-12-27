package com.stocknews.marketdata.us.market;

import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataService;
import com.stocknews.marketdata.us.fmp.FmpProfileService;
import com.stocknews.sector.StockSymbolNormalizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Combined US market data. Answers at once from PostgreSQL and has stale symbols refreshed in the background, so a
 * request never waits for a provider.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UsMarketDataService {
    private final UsSavedMarketDataReader reader;
    private final UsReserveService reserveService;
    private final FinnhubMarketDataService finnhubService;
    private final UsMarketRefreshService refreshService;
    private final UsMarketDataMerger merger;
    private final FmpProfileService fmpProfileService;

    public UsMarketResponse getMarketData(List<String> requestedSymbols, boolean details) {
        // NSE and BSE tickers are not US symbols; FMP would reject the whole batch for one of them.
        List<String> symbols = StockSymbolNormalizer.normalize(requestedSymbols).stream()
                .filter(symbol -> !symbol.endsWith(".NS") && !symbol.endsWith(".BO"))
                .toList();
        Map<String, UsSavedMarketData> saved = reader.read(symbols);

        requestRefresh(saved, details);

        List<UsMarketRow> rows = saved.entrySet().stream()
                .filter(entry -> entry.getValue().hasMarketData())
                .map(entry -> merger.merge(entry.getKey(), entry.getValue()))
                .toList();
        List<String> refreshing = refreshService.pending(symbols);
        log.info("US market data: {} requested, {} returned, {} refreshing",
                symbols.size(), rows.size(), refreshing.size());
        return new UsMarketResponse(rows, refreshing);
    }

    private void requestRefresh(Map<String, UsSavedMarketData> saved, boolean details) {
        List<String> stalePrices = symbolsWhere(saved, row -> finnhubService.needsPrice(row.finnhub()));
        List<String> staleRatios = details
                ? symbolsWhere(saved, row -> finnhubService.needsDetails(row.finnhub())) : List.of();
        List<String> staleProfiles = details
                ? symbolsWhere(saved, row -> fmpProfileService.needsFetch(row.fmp())) : List.of();
        // Checked again when their turn comes: Finnhub and FMP go first and usually fill the gaps.
        List<String> reserveQuotes = reserveService.needingQuote(saved, details);
        List<String> reserveOverviews = details ? reserveService.needingOverview(saved) : List.of();
        refreshService.request(stalePrices, staleRatios, staleProfiles, reserveQuotes, reserveOverviews);
    }

    private static List<String> symbolsWhere(Map<String, UsSavedMarketData> saved,
                                             Predicate<UsSavedMarketData> condition) {
        return saved.entrySet().stream().filter(entry -> condition.test(entry.getValue()))
                .map(Map.Entry::getKey).toList();
    }
}
