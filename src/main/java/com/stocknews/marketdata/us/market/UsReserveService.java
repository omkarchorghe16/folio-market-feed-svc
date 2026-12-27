package com.stocknews.marketdata.us.market;

import com.stocknews.marketdata.MarketValue;
import com.stocknews.marketdata.us.alphavantage.AlphaVantageOverviewService;
import com.stocknews.marketdata.us.twelvedata.TwelveDataQuoteService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Decides which US symbols still need a reserve provider after Finnhub and FMP, and asks it: Twelve Data for a missing or
 * old price, volume or 52-week range of a stock or ETF, Alpha Vantage for a company's missing market cap or sector.
 */
@Service
@RequiredArgsConstructor
public class UsReserveService {
    /** Finnhub prices are refreshed every 15 minutes, so one this old means that Finnhub does not answer. */
    static final Duration PRICE_OUTDATED = Duration.ofHours(6);

    private final UsSavedMarketDataReader reader;
    private final UsMarketDataMerger merger;
    private final TwelveDataQuoteService twelveDataService;
    private final AlphaVantageOverviewService alphaVantageService;

    /** The symbols to ask Twelve Data for; without {@code details} only the price counts. */
    public List<String> needingQuote(Map<String, UsSavedMarketData> saved, boolean details) {
        if (!twelveDataService.isAvailable()) {
            return List.of();
        }
        return saved.entrySet().stream()
                .filter(entry -> twelveDataService.needsFetch(entry.getValue().twelveData())
                        && lacksQuote(entry.getKey(), entry.getValue(), details))
                .map(Map.Entry::getKey)
                .toList();
    }

    /** The companies to ask Alpha Vantage for. */
    public List<String> needingOverview(Map<String, UsSavedMarketData> saved) {
        if (!alphaVantageService.isAvailable()) {
            return List.of();
        }
        return saved.entrySet().stream()
                .filter(entry -> alphaVantageService.needsFetch(entry.getValue().alphaVantage())
                        && lacksCompanyFigures(entry.getKey(), entry.getValue()))
                .map(Map.Entry::getKey)
                .toList();
    }

    public boolean isReadyForQuotes() {
        return twelveDataService.isReadyForNextCall();
    }

    /** Asks only for the symbols that Finnhub and FMP have not filled in the meantime. */
    public void refreshQuotes(List<String> symbols) {
        twelveDataService.refresh(needingQuote(reader.read(symbols), true));
    }

    public void refreshOverview(String symbol) {
        needingOverview(reader.read(List.of(symbol))).forEach(alphaVantageService::refreshReserve);
    }

    private boolean lacksQuote(String symbol, UsSavedMarketData saved, boolean details) {
        if (!saved.hasMarketData()) {
            return true;
        }
        UsMarketRow row = merger.merge(symbol, saved);
        return isOutdated(row.price()) || details && (row.volume() == null || row.week52High() == null);
    }

    private boolean lacksCompanyFigures(String symbol, UsSavedMarketData saved) {
        if (saved.listed() != null && saved.listed().etf()) {
            return false;
        }
        if (!saved.hasMarketData()) {
            return true;
        }
        UsMarketRow row = merger.merge(symbol, saved);
        boolean etf = row.etf() != null && row.etf().value();
        return !etf && (row.marketCap() == null || row.sector() == null);
    }

    private static boolean isOutdated(MarketValue<?> price) {
        return price == null || price.asOf() == null || price.asOf().isBefore(Instant.now().minus(PRICE_OUTDATED));
    }
}
