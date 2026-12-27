package com.stocknews.marketdata.us.market;

import com.stocknews.marketdata.symbols.ListedSymbolRow;
import com.stocknews.marketdata.us.alphavantage.AlphaVantageOverviewService;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketData;
import com.stocknews.marketdata.us.fmp.FmpProperties;
import com.stocknews.marketdata.us.fmp.FmpStockProfile;
import com.stocknews.marketdata.us.twelvedata.TwelveDataQuoteService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UsReserveServiceTest {
    private final UsSavedMarketDataReader reader = mock(UsSavedMarketDataReader.class);
    private final TwelveDataQuoteService twelveData = mock(TwelveDataQuoteService.class);
    private final AlphaVantageOverviewService alphaVantage = mock(AlphaVantageOverviewService.class);
    private final UsReserveService service = new UsReserveService(reader,
            new UsMarketDataMerger(new FmpProperties(), JsonMapper.builder().build()), twelveData, alphaVantage);

    @BeforeEach
    void setUp() {
        when(twelveData.isAvailable()).thenReturn(true);
        when(twelveData.needsFetch(any())).thenReturn(true);
        when(alphaVantage.isAvailable()).thenReturn(true);
        when(alphaVantage.needsFetch(any())).thenReturn(true);
    }

    @Test
    void asksForSymbolsWithoutARecentPriceAndWithDetailsForThoseWithoutVolume() {
        Map<String, UsSavedMarketData> saved = new LinkedHashMap<>();
        saved.put("NEW", nothing(false));
        saved.put("OLD", priced(LocalDateTime.now().minusHours(7), false));
        saved.put("FRESH", priced(LocalDateTime.now(), false));

        assertEquals(List.of("NEW", "OLD"), service.needingQuote(saved, false));
        assertEquals(List.of("NEW", "OLD", "FRESH"), service.needingQuote(saved, true));
    }

    @Test
    void asksAlphaVantageForCompaniesOnly() {
        Map<String, UsSavedMarketData> saved = new LinkedHashMap<>();
        saved.put("AAPL", priced(LocalDateTime.now(), false));
        saved.put("SPY", priced(LocalDateTime.now(), true));
        saved.put("QQQ", nothing(true));

        assertEquals(List.of("AAPL"), service.needingOverview(saved));
    }

    @Test
    void asksNobodyWithoutAKeyOrAfterALimit() {
        when(twelveData.isAvailable()).thenReturn(false);
        when(alphaVantage.isAvailable()).thenReturn(false);

        assertEquals(List.of(), service.needingQuote(Map.of("NEW", nothing(false)), true));
        assertEquals(List.of(), service.needingOverview(Map.of("NEW", nothing(false))));
    }

    @Test
    void leavesOutWhatFinnhubAndFmpFilledMeanwhile() {
        UsSavedMarketData filled = priced(LocalDateTime.now(), false);
        filled.finnhub().setWeek52High(BigDecimal.TEN);
        FmpStockProfile fmp = new FmpStockProfile();
        fmp.setVolume(5L);
        fmp.setMarketCap(BigDecimal.TEN);
        fmp.setSector("Technology");
        fmp.setUpdatedDate(LocalDateTime.now());
        UsSavedMarketData complete = new UsSavedMarketData(filled.finnhub(), fmp, null, null, null);
        when(reader.read(List.of("AAPL", "NEW")))
                .thenReturn(new LinkedHashMap<>(Map.of("AAPL", complete, "NEW", nothing(false))));
        when(reader.read(List.of("AAPL"))).thenReturn(Map.of("AAPL", complete));

        service.refreshQuotes(List.of("AAPL", "NEW"));
        service.refreshOverview("AAPL");

        verify(twelveData).refresh(List.of("NEW"));
        verify(alphaVantage, never()).refreshReserve(anyString());
    }

    private static UsSavedMarketData nothing(boolean etf) {
        return new UsSavedMarketData(null, null, null, null, listed(etf));
    }

    private static UsSavedMarketData priced(LocalDateTime saved, boolean etf) {
        FinnhubMarketData row = new FinnhubMarketData();
        row.setPrice(BigDecimal.TEN);
        row.setUpdatedDate(saved);
        return new UsSavedMarketData(row, null, null, null, listed(etf));
    }

    private static ListedSymbolRow listed(boolean etf) {
        return new ListedSymbolRow("X", "Example", etf, "NASDAQ", null, null);
    }
}
