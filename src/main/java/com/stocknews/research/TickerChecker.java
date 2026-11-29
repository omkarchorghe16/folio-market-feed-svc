package com.stocknews.research;

import com.stocknews.dto.SectorAnalysisContent;
import com.stocknews.dto.TickerCheck;
import com.stocknews.india.nse.NseSymbol;
import com.stocknews.india.nse.NseSymbolService;
import com.stocknews.model.SectorMarket;
import com.stocknews.us.nasdaq.NasdaqSymbol;
import com.stocknews.us.nasdaq.NasdaqSymbolService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Checks the companies of an analysis against the stored NSE or US symbol list. It runs when an analysis is read, so
 * saved analyses are checked too and follow the latest list. Only the company and ticker pair is checked.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TickerChecker {
    /** What a model writes when it has no ticker. */
    private static final Set<String> NO_TICKER = Set.of("", "-", "N/A", "NA", "NONE", "PRIVATE", "UNLISTED");

    /** An exchange written before or after a ticker: NSE:TCS, TCS:NSE or TCS (NSE). */
    private static final Pattern EXCHANGE_MARK = Pattern.compile(
            "^(NSE|BSE|NASDAQ|NYSE):\\s*|\\s*(:(NSE|BSE|NASDAQ|NYSE)|\\((NSE|BSE|NASDAQ|NYSE)\\))$");

    private final NasdaqSymbolService nasdaqSymbolService;
    private final NseSymbolService nseSymbolService;

    private record Pair(String name, String symbol) {
    }

    /** One result per company and ticker; none when the market's list is not downloaded. */
    public List<TickerCheck> checkTickers(SectorMarket market, SectorAnalysisContent content) {
        List<Pair> pairs = Stream.concat(
                        content.companies().stream().map(company -> new Pair(company.name(), company.symbol())),
                        content.competition() == null ? Stream.<Pair>empty() : content.competition().competitors()
                                .stream().map(company -> new Pair(company.name(), company.symbol())))
                .filter(pair -> pair.symbol() != null
                        && !NO_TICKER.contains(pair.symbol().trim().toUpperCase(Locale.ROOT)))
                .distinct()
                .toList();
        if (pairs.isEmpty()) {
            return List.of();
        }
        Map<String, String> namesBySymbol;
        try {
            namesBySymbol = readListedNames(market);
        } catch (ResponseStatusException exception) {
            log.warn("Tickers not checked: market={} reason={}", market, exception.getReason());
            return List.of();
        }
        return pairs.stream().map(pair -> check(market, pair, namesBySymbol)).toList();
    }

    private Map<String, String> readListedNames(SectorMarket market) {
        Stream<Map.Entry<String, String>> listed = market == SectorMarket.INDIA
                ? nseSymbolService.search(null, null, null).stream()
                        .map((NseSymbol symbol) -> Map.entry(symbol.symbol(), String.valueOf(symbol.name())))
                : nasdaqSymbolService.search(null, null, null).stream()
                        .map((NasdaqSymbol symbol) -> Map.entry(symbol.symbol(), String.valueOf(symbol.name())));
        return listed.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue,
                (first, second) -> first, LinkedHashMap::new));
    }

    private static TickerCheck check(SectorMarket market, Pair pair, Map<String, String> namesBySymbol) {
        String listedName = namesBySymbol.get(toListSymbol(market, pair.symbol()));
        if (listedName == null) {
            return new TickerCheck(pair.name(), pair.symbol(), TickerCheck.Status.NOT_LISTED, null);
        }
        TickerCheck.Status status = CompanyNames.areSame(pair.name(), listedName)
                ? TickerCheck.Status.MATCH : TickerCheck.Status.OTHER_COMPANY;
        // The US list adds the kind of security after a dash.
        return new TickerCheck(pair.name(), pair.symbol(), status, listedName.split(" - ", 2)[0]);
    }

    /** Without an exchange prefix or suffix, written as the list writes it. */
    private static String toListSymbol(SectorMarket market, String written) {
        String symbol = EXCHANGE_MARK.matcher(written.trim().toUpperCase(Locale.ROOT)).replaceAll("");
        return market == SectorMarket.INDIA
                ? symbol.replaceFirst("\\.(NS|BO)$", "")
                : symbol.replace('-', '.').replace('/', '.');
    }
}
