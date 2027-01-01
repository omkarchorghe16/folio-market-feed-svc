package com.stocknews.marketdata.us.sec;

import com.stocknews.common.config.CacheConfig;
import com.stocknews.marketdata.symbols.ListedSymbolRow;
import com.stocknews.marketdata.symbols.ListedSymbolService;
import com.stocknews.marketdata.symbols.SymbolMarket;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The US symbol of a company by the key of its name ({@link UsCompanyNames#key}), from the lists of listed securities. */
@Component
@RequiredArgsConstructor
class UsCompanySymbols {
    /** Companies whose name in the symbol list is another one, or misspelt there. */
    private static final Map<String, String> SYMBOL_BY_OTHER_NAME = Map.of(
            "generac", "GNRC",
            "nokia oyj", "NOK",
            "olema pharmaceuticals", "OLMA",
            "pg and e", "PCG",
            "xpeng", "XPEV");

    private final ListedSymbolService listedSymbolService;

    @Cacheable(cacheNames = CacheConfig.US_COMPANY_SYMBOLS, unless = "#result.isEmpty()")
    public Map<String, String> findByNameKey() {
        List<ListedSymbolRow> companies = listedSymbolService.findSymbols(SymbolMarket.US).stream()
                // A dollar sign marks a preferred share.
                .filter(row -> !row.etf() && row.name() != null && !row.symbol().contains("$"))
                // A company's warrants and units have longer symbols than its shares.
                .sorted(Comparator.comparing((ListedSymbolRow row) -> row.symbol().length()).thenComparing(ListedSymbolRow::symbol))
                .toList();
        if (companies.isEmpty()) {
            return Map.of();
        }
        Map<String, String> symbols = new HashMap<>();
        companies.forEach(row -> symbols.putIfAbsent(UsCompanyNames.key(row.name()), row.symbol()));
        SYMBOL_BY_OTHER_NAME.forEach((name, symbol) -> symbols.put(UsCompanyNames.key(name), symbol));
        return Map.copyOf(symbols);
    }
}
