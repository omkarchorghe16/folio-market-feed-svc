package com.stocknews.us.market;

import com.stocknews.dto.UsMarketResponse;
import com.stocknews.dto.UsMarketRow;
import com.stocknews.model.FinnhubMarketData;
import com.stocknews.model.FmpStockProfile;
import com.stocknews.repository.FinnhubMarketDataRepository;
import com.stocknews.repository.FmpStockProfileRepository;
import com.stocknews.service.FmpProfileService;
import com.stocknews.service.StockSymbolNormalizer;
import com.stocknews.us.finnhub.FinnhubMarketDataService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Combined US market data. Answers at once from PostgreSQL and has stale symbols refreshed in the background, so a
 * request never waits for a provider.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UsMarketDataService {
    private final FinnhubMarketDataRepository finnhubRepository;
    private final FmpStockProfileRepository fmpRepository;
    private final FinnhubMarketDataService finnhubService;
    private final UsMarketRefreshService refreshService;
    private final UsMarketDataMerger merger;
    private final FmpProfileService fmpProfileService;

    public UsMarketResponse getMarketData(List<String> requestedSymbols, boolean details) {
        // NSE and BSE tickers are not US symbols; FMP would reject the whole batch for one of them.
        List<String> symbols = StockSymbolNormalizer.normalize(requestedSymbols).stream()
                .filter(symbol -> !symbol.endsWith(".NS") && !symbol.endsWith(".BO"))
                .toList();
        Map<String, FinnhubMarketData> finnhub = finnhubRepository.findAllBySymbolIn(symbols).stream()
                .collect(Collectors.toMap(FinnhubMarketData::getSymbol, Function.identity()));
        Map<String, FmpStockProfile> fmp = fmpRepository.findAllBySymbolIn(symbols).stream()
                .collect(Collectors.toMap(FmpStockProfile::getSymbol, Function.identity()));

        requestRefresh(symbols, details, finnhub, fmp);

        List<UsMarketRow> rows = new ArrayList<>();
        for (String symbol : symbols) {
            if (finnhub.containsKey(symbol) || fmp.containsKey(symbol)) {
                rows.add(merger.merge(symbol, finnhub.get(symbol), fmp.get(symbol)));
            }
        }
        List<String> refreshing = refreshService.pending(symbols);
        log.info("US market data: {} requested, {} returned, {} refreshing",
                symbols.size(), rows.size(), refreshing.size());
        return new UsMarketResponse(rows, refreshing);
    }

    private void requestRefresh(List<String> symbols, boolean details, Map<String, FinnhubMarketData> finnhub,
                                Map<String, FmpStockProfile> fmp) {
        List<String> stalePrices = symbols.stream()
                .filter(symbol -> finnhubService.needsPrice(finnhub.get(symbol)))
                .toList();
        List<String> staleRatios = details ? symbols.stream()
                .filter(symbol -> finnhubService.needsDetails(finnhub.get(symbol)))
                .toList() : List.of();
        List<String> staleProfiles = details ? symbols.stream()
                .filter(symbol -> fmpProfileService.needsFetch(fmp.get(symbol)))
                .toList() : List.of();
        refreshService.request(stalePrices, staleRatios, staleProfiles);
    }
}
