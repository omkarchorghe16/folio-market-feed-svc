package com.stocknews.marketdata.india.market;

import com.stocknews.common.model.CompanyMarketCaps;
import com.stocknews.marketdata.india.nse.NseDailyStats;
import com.stocknews.marketdata.india.nse.NseDailyStatsRepository;
import com.stocknews.marketdata.symbols.ListedSymbolRow;
import com.stocknews.marketdata.symbols.ListedSymbolService;
import com.stocknews.marketdata.symbols.SymbolMarket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CompanyMarketCapServiceTest {
    private final ListedSymbolService listedSymbolService = mock(ListedSymbolService.class);
    private final NseDailyStatsRepository nseDailyStatsRepository = mock(NseDailyStatsRepository.class);
    private final CompanyMarketCapService service = new CompanyMarketCapService(listedSymbolService, nseDailyStatsRepository);

    @ParameterizedTest
    @CsvSource({"L&T Finance Ltd., L & T FINANCE LIMITED", "The Federal Bank Ltd, Federal Bank Limited",
            "TVS Motor Co. Ltd, TVS Motor Company Limited", "TATA CAPITAL LIMITED EQ, Tata Capital Limited",
            "Kanohar Electricals Ltd Equity, Kanohar Electricals Limited"})
    void namesWrittenDifferentlyHaveOneKey(String written, String listed) {
        assertEquals(CompanyMarketCaps.nameKey(listed), CompanyMarketCaps.nameKey(written));
    }

    @Test
    void differentCompaniesKeepDifferentKeys() {
        assertNotEquals(CompanyMarketCaps.nameKey("Tata Steel Ltd"), CompanyMarketCaps.nameKey("Tata Power Company Ltd"));
    }

    @Test
    void findsACompanyByItsNameTodayAndByItsFormerName() {
        when(listedSymbolService.findSymbols(SymbolMarket.INDIA)).thenReturn(List.of(company("LODHA", "Lodha Developers Limited"),
                company("SAMPLE", "Sample Bank Limited"), company("NOVALUE", "No Value Limited")));
        when(nseDailyStatsRepository.findAll()).thenReturn(List.of(stats("LODHA", "300"), stats("SAMPLE", "200"), stats("NOVALUE", null)));

        CompanyMarketCaps marketCaps = service.findMarketCaps();

        assertEquals(new BigDecimal("200"), marketCaps.findRupees("SAMPLE BANK LTD."));
        assertEquals(new BigDecimal("300"), marketCaps.findRupees("Macrotech Developers Ltd"));
        assertNull(marketCaps.findRupees("No Value Ltd"));
        assertNull(marketCaps.findRupees("Not Listed Ltd"));
        assertNull(marketCaps.findRupees(null));
    }

    private static ListedSymbolRow company(String symbol, String name) {
        return new ListedSymbolRow(symbol, name, false, "NSE", "EQ", null);
    }

    private static NseDailyStats stats(String symbol, String marketCap) {
        NseDailyStats stats = new NseDailyStats();
        stats.setSymbol(symbol);
        stats.setMarketCap(marketCap == null ? null : new BigDecimal(marketCap));
        return stats;
    }
}
