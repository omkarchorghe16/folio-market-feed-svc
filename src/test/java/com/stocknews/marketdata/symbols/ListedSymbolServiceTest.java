package com.stocknews.marketdata.symbols;

import com.stocknews.common.config.CacheConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ListedSymbolService.class, CacheConfig.class})
class ListedSymbolServiceTest {
    @Autowired
    private ListedSymbolService service;

    @Autowired
    private CacheManager caches;

    // The cache outlives the test's rolled-back transaction, so each test starts and leaves it empty.
    @BeforeEach
    @AfterEach
    void emptyTheCache() {
        caches.getCache(CacheConfig.LISTED_SYMBOLS).clear();
    }

    @Test
    void aCompanyOnBothExchangesIsListedOnceWithItsNseSymbol() {
        service.replaceLists(Map.of(
                SymbolSource.NSE_EQUITY, List.of(row("TCS", "NSE", "INE467B01029"), row("ZEAL", "NSE", "INE000Z01010")),
                SymbolSource.BSE_EQUITY, List.of(row("TCSBSE", "BSE", "INE467B01029"), row("ZEAL", "BSE", "INE111Z01010"),
                        row("COSMOFE", "BSE", "INE124B01018"))));

        assertEquals(List.of("NSE:TCS", "NSE:ZEAL", "BSE:COSMOFE"), service.findSymbols(SymbolMarket.INDIA).stream()
                .map(row -> row.exchange() + ":" + row.symbol()).toList());
        assertTrue(service.findSymbols(SymbolMarket.US).isEmpty());
    }

    @Test
    void replacingOneListKeepsTheOthersAndDropsTheCachedCopy() {
        service.replaceLists(Map.of(SymbolSource.NSE_EQUITY, List.of(row("TCS", "NSE", "A")),
                SymbolSource.NSE_SME, List.of(row("TAC", "NSE", "B"))));
        assertSame(service.findSymbols(SymbolMarket.INDIA), service.findSymbols(SymbolMarket.INDIA));

        service.replaceLists(Map.of(SymbolSource.NSE_EQUITY, List.of(row("INFY", "NSE", "C"), row("INFY", "NSE", "C"))));

        assertEquals(List.of("INFY", "TAC"),
                service.findSymbols(SymbolMarket.INDIA).stream().map(ListedSymbolRow::symbol).toList());
        assertFalse(service.hasEveryList(SymbolMarket.INDIA));
    }

    @Test
    void aVeryLongNameIsCut() {
        service.replaceLists(Map.of(SymbolSource.OTHER_LISTED,
                List.of(new ListedSymbolRow("LONG", "x".repeat(900), false, "NYSE", null, null))));

        assertEquals(500, service.findSymbols(SymbolMarket.US).getFirst().name().length());
    }

    private static ListedSymbolRow row(String symbol, String exchange, String isin) {
        return new ListedSymbolRow(symbol, symbol + " Limited", false, exchange, null, isin);
    }
}
