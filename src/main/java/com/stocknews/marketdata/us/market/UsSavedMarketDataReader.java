package com.stocknews.marketdata.us.market;

import com.stocknews.marketdata.symbols.ListedSymbolRow;
import com.stocknews.marketdata.symbols.ListedSymbolService;
import com.stocknews.marketdata.symbols.SymbolMarket;
import com.stocknews.marketdata.us.alphavantage.AlphaVantageOverview;
import com.stocknews.marketdata.us.alphavantage.AlphaVantageOverviewRepository;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketData;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataRepository;
import com.stocknews.marketdata.us.fmp.FmpStockProfile;
import com.stocknews.marketdata.us.fmp.FmpStockProfileRepository;
import com.stocknews.marketdata.us.twelvedata.TwelveDataQuote;
import com.stocknews.marketdata.us.twelvedata.TwelveDataQuoteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Reads the saved rows of every US provider. */
@Component
@RequiredArgsConstructor
public class UsSavedMarketDataReader {
    private final FinnhubMarketDataRepository finnhubRepository;
    private final FmpStockProfileRepository fmpRepository;
    private final TwelveDataQuoteRepository twelveDataRepository;
    private final AlphaVantageOverviewRepository alphaVantageRepository;
    private final ListedSymbolService listedSymbolService;

    /** One entry per symbol, in the order asked for. */
    public Map<String, UsSavedMarketData> read(List<String> symbols) {
        Map<String, FinnhubMarketData> finnhub =
                bySymbol(finnhubRepository.findAllBySymbolIn(symbols), FinnhubMarketData::getSymbol);
        Map<String, FmpStockProfile> fmp =
                bySymbol(fmpRepository.findAllBySymbolIn(symbols), FmpStockProfile::getSymbol);
        Map<String, TwelveDataQuote> twelveData =
                bySymbol(twelveDataRepository.findAllById(symbols), TwelveDataQuote::getSymbol);
        Map<String, AlphaVantageOverview> alphaVantage =
                bySymbol(alphaVantageRepository.findAllBySymbolIn(symbols), AlphaVantageOverview::getSymbol);
        Set<String> wanted = Set.copyOf(symbols);
        Map<String, ListedSymbolRow> listed = bySymbol(listedSymbolService.findSymbols(SymbolMarket.US).stream()
                .filter(row -> wanted.contains(row.symbol())).toList(), ListedSymbolRow::symbol);

        Map<String, UsSavedMarketData> saved = new LinkedHashMap<>();
        symbols.forEach(symbol -> saved.put(symbol, new UsSavedMarketData(finnhub.get(symbol), fmp.get(symbol),
                twelveData.get(symbol), alphaVantage.get(symbol), listed.get(symbol))));
        return saved;
    }

    private static <T> Map<String, T> bySymbol(Collection<T> rows, Function<T, String> symbol) {
        return rows.stream().collect(Collectors.toMap(symbol, Function.identity()));
    }
}
