package com.stocknews.marketdata.india.market;

import com.stocknews.common.model.AuditedEntity;
import com.stocknews.marketdata.india.IndiaSymbols;
import com.stocknews.marketdata.india.tapetide.TapetideProperties;
import com.stocknews.marketdata.india.tapetide.TapetideStockDataset;
import com.stocknews.marketdata.india.tapetide.TapetideStockDatasetRepository;
import com.stocknews.marketdata.india.upstox.UpstoxProperties;
import com.stocknews.marketdata.india.upstox.UpstoxStockFundamentals;
import com.stocknews.marketdata.india.upstox.UpstoxStockFundamentalsRepository;
import com.stocknews.marketdata.india.upstox.UpstoxStockQuote;
import com.stocknews.marketdata.india.upstox.UpstoxStockQuoteRepository;
import com.stocknews.marketdata.india.market.TapetideProfileReader.TapetideProfile;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Combined India market data. Answers at once from PostgreSQL and has stale symbols refreshed in the background, so a
 * request never waits for a provider.
 */
@Service
@Slf4j
public class IndiaMarketDataService {
    private static final String PROFILE_DATASET = "profile";
    /** Upstox quotes are live; a saved one younger than this is not fetched again. */
    static final Duration QUOTE_MAX_AGE = Duration.ofSeconds(50);

    private final UpstoxStockQuoteRepository quoteRepository;
    private final TapetideStockDatasetRepository datasetRepository;
    private final UpstoxStockFundamentalsRepository fundamentalsRepository;
    private final TapetideProfileReader profileReader;
    private final IndiaMarketDataMerger merger;
    private final IndiaMarketRefreshService refreshService;
    private final TapetideProperties tapetideProperties;
    private final UpstoxProperties upstoxProperties;
    private final Clock clock;

    @Autowired
    public IndiaMarketDataService(UpstoxStockQuoteRepository quoteRepository,
                                  TapetideStockDatasetRepository datasetRepository,
                                  UpstoxStockFundamentalsRepository fundamentalsRepository,
                                  TapetideProfileReader profileReader, IndiaMarketDataMerger merger,
                                  IndiaMarketRefreshService refreshService, TapetideProperties tapetideProperties,
                                  UpstoxProperties upstoxProperties) {
        this(quoteRepository, datasetRepository, fundamentalsRepository, profileReader, merger, refreshService,
                tapetideProperties, upstoxProperties, Clock.systemDefaultZone());
    }

    IndiaMarketDataService(UpstoxStockQuoteRepository quoteRepository,
                           TapetideStockDatasetRepository datasetRepository,
                           UpstoxStockFundamentalsRepository fundamentalsRepository,
                           TapetideProfileReader profileReader, IndiaMarketDataMerger merger,
                           IndiaMarketRefreshService refreshService, TapetideProperties tapetideProperties,
                           UpstoxProperties upstoxProperties, Clock clock) {
        this.quoteRepository = quoteRepository;
        this.datasetRepository = datasetRepository;
        this.fundamentalsRepository = fundamentalsRepository;
        this.profileReader = profileReader;
        this.merger = merger;
        this.refreshService = refreshService;
        this.tapetideProperties = tapetideProperties;
        this.upstoxProperties = upstoxProperties;
        this.clock = clock;
    }

    /** Rows are keyed by the bare NSE symbol, so RELIANCE.NS comes back as RELIANCE. */
    public IndiaMarketResponse getMarketData(List<String> requestedSymbols, boolean details) {
        List<String> symbols = requestedSymbols.stream()
                .map(raw -> IndiaSymbols.normalize(raw, "India market data"))
                .flatMap(Optional::stream)
                .distinct()
                .toList();
        Map<String, UpstoxStockQuote> quotes = findQuotes(symbols);
        // The page's profile (with ratings and peers) is the one saved last; older variants are ignored.
        Map<String, TapetideStockDataset> profiles = bySymbol(
                datasetRepository.findAllByDatasetAndSymbolIn(PROFILE_DATASET, symbols),
                TapetideStockDataset::getSymbol);
        Map<String, UpstoxStockFundamentals> fundamentals = bySymbol(
                fundamentalsRepository.findAllBySymbolIn(symbols), UpstoxStockFundamentals::getSymbol);

        requestRefresh(symbols, details, quotes, profiles, fundamentals);

        List<IndiaMarketRow> rows = new ArrayList<>();
        for (String symbol : symbols) {
            TapetideProfile profile = Optional.ofNullable(profiles.get(symbol))
                    .flatMap(profileReader::read)
                    .orElse(null);
            if (profile != null || quotes.containsKey(symbol) || fundamentals.containsKey(symbol)) {
                rows.add(merger.merge(symbol, profile, quotes.get(symbol), fundamentals.get(symbol)));
            }
        }
        List<String> refreshing = refreshService.pending(symbols);
        log.info("India market data: {} requested, {} returned, {} refreshing",
                symbols.size(), rows.size(), refreshing.size());
        return new IndiaMarketResponse(rows, refreshing);
    }

    /** The NSE quote of each symbol, or the BSE one of a company that is only there. */
    private Map<String, UpstoxStockQuote> findQuotes(List<String> symbols) {
        Map<String, UpstoxStockQuote> quotes = new HashMap<>(bySymbol(
                quoteRepository.findAllByExchangeAndSymbolIn("NSE", symbols), UpstoxStockQuote::getSymbol));
        List<String> others = symbols.stream().filter(symbol -> !quotes.containsKey(symbol)).toList();
        if (!others.isEmpty()) {
            quotes.putAll(bySymbol(quoteRepository.findAllByExchangeAndSymbolIn("BSE", others),
                    UpstoxStockQuote::getSymbol));
        }
        return quotes;
    }

    private void requestRefresh(List<String> symbols, boolean details, Map<String, UpstoxStockQuote> quotes,
                                Map<String, TapetideStockDataset> profiles,
                                Map<String, UpstoxStockFundamentals> fundamentals) {
        List<String> staleQuotes = symbols.stream()
                .filter(symbol -> isOlderThan(quotes.get(symbol), QUOTE_MAX_AGE))
                .toList();
        Duration profileAge = Duration.ofMinutes(tapetideProperties.getDataRefreshMinutes());
        List<String> staleProfiles = details ? symbols.stream()
                .filter(symbol -> isOlderThan(profiles.get(symbol), profileAge))
                .toList() : List.of();
        // Upstox ratios are only needed where the Tapetide profile is missing or old.
        Duration fundamentalsAge = Duration.ofMinutes(upstoxProperties.getFundamentalsRefreshMinutes());
        List<String> staleFundamentals = staleProfiles.stream()
                .filter(symbol -> isOlderThan(fundamentals.get(symbol), fundamentalsAge))
                .toList();
        refreshService.request(staleQuotes, staleProfiles, staleFundamentals);
    }

    private boolean isOlderThan(AuditedEntity row, Duration age) {
        return row == null || row.getUpdatedDate() == null
                || row.getUpdatedDate().isBefore(LocalDateTime.now(clock).minus(age));
    }

    /** One row per symbol: the most recently saved one. */
    private static <T extends AuditedEntity> Map<String, T> bySymbol(List<T> rows, Function<T, String> symbol) {
        BinaryOperator<T> newest = BinaryOperator.maxBy(Comparator.comparing(AuditedEntity::getUpdatedDate));
        return rows.stream().collect(Collectors.toMap(symbol, Function.identity(), newest));
    }
}
