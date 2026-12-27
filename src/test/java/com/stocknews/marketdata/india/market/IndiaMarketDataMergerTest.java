package com.stocknews.marketdata.india.market;

import com.stocknews.marketdata.india.nse.NseDailyStats;
import com.stocknews.marketdata.symbols.ListedSymbolRow;
import com.stocknews.marketdata.india.tapetide.TapetideStockDataset;
import com.stocknews.marketdata.india.upstox.UpstoxStockFundamentals;
import com.stocknews.marketdata.india.upstox.UpstoxStockQuote;
import tools.jackson.databind.json.JsonMapper;
import com.stocknews.marketdata.india.market.TapetideProfileReader.TapetideProfile;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class IndiaMarketDataMergerTest {
    private static final LocalDateTime SAVED = LocalDateTime.of(2026, 11, 21, 12, 0);

    private final TapetideProfileReader reader = new TapetideProfileReader(JsonMapper.builderWithJackson2Defaults().build());
    private final IndiaMarketDataMerger merger = new IndiaMarketDataMerger();

    @Test
    void readsATapetideProfileAndConvertsCroreToRupees() {
        TapetideProfile profile = profile();

        assertEquals(0, new BigDecimal("1000000000").compareTo(profile.company().marketCap()));
        assertEquals("2 Buy / 1 Hold / 0 Sell", profile.company().analystRatings());
        assertEquals(new BigDecimal("12"), profile.company().salesCagr3y());
        assertEquals("Strong cash • Low debt", profile.company().pros());
        assertEquals("Equity", profile.assetType());
        assertNull(profile.company().eps());
    }

    @Test
    void takesTheNewerUpstoxPriceAndRatiosAndKeepsTheOtherTapetideValues() {
        UpstoxStockQuote quote = quote("2026-11-27T15:30:00+05:30");
        UpstoxStockFundamentals ratios = ratios(SAVED.plusDays(8));

        IndiaMarketRow row = merger.merge("RELIANCE", profile(), quote, ratios, null, null);

        assertEquals("Upstox", row.price().source());
        assertEquals(new BigDecimal("1300"), row.previousClose().value());
        assertEquals("Upstox", row.peRatio().source());
        assertEquals("Tapetide", row.roce().source());
        assertEquals("Tapetide", row.companyName().source());
    }

    @Test
    void keepsTapetideWhenItIsNewer() {
        IndiaMarketRow row = merger.merge("RELIANCE", profile(), quote("2026-11-01T15:30:00+05:30"),
                ratios(SAVED.minusDays(8)), null, null);

        assertEquals("Tapetide", row.price().source());
        assertEquals("Tapetide", row.peRatio().source());
    }

    @Test
    void worksWithUpstoxAlone() {
        IndiaMarketRow row = merger.merge("RELIANCE", null, quote("2026-11-27T15:30:00+05:30"), ratios(SAVED), null, null);

        assertEquals("Upstox", row.price().source());
        assertEquals("Refineries", row.industry().value());
        assertNull(row.company());
    }

    @Test
    void nseFillsWhatNoOtherProviderHas() {
        IndiaMarketRow row = merger.merge("TAC", null, quote("2026-12-24T15:59:00+05:30"), null, daily(24),
                new ListedSymbolRow("TAC", "TAC Infosec Limited", false, "NSE", "SM", null));

        assertEquals("Upstox", row.price().source());
        assertEquals("NSE", row.marketCap().source());
        assertEquals(new BigDecimal("786"), row.week52High().value());
        assertEquals(new BigDecimal("233.7"), row.week52Low().value());
        assertEquals(new BigDecimal("21.59"), row.peRatio().value());
        assertEquals("TAC Infosec Limited", row.companyName().value());
        assertEquals("Equity", row.assetType().value());
    }

    @Test
    void nseClosingPriceTakesOverWhenUpstoxStoppedAnswering() {
        IndiaMarketRow row = merger.merge("TAC", null, quote("2026-12-22T15:59:00+05:30"), null, daily(24), null);

        assertEquals("NSE", row.price().source());
        assertEquals(new BigDecimal("292.2"), row.price().value());
        assertEquals(new BigDecimal("-15.35"), row.change().value());
        assertEquals(-4.99, row.changePercentage().value().doubleValue(), 0.01);
        assertEquals("2026-12-24T10:00:00Z", row.price().asOf().toString());
    }

    @Test
    void nseReplacesFiguresThatAreOverAWeekOlder() {
        IndiaMarketRow outdated = merger.merge("RELIANCE", profile(), null, null, daily(24), null);
        NseDailyStats sameWeek = daily(24);
        sameWeek.setTradeDate(LocalDate.of(2026, 11, 24));
        IndiaMarketRow recent = merger.merge("RELIANCE", profile(), null, null, sameWeek, null);

        assertEquals("NSE", outdated.marketCap().source());
        assertEquals("NSE", outdated.peRatio().source());
        assertEquals("Tapetide", outdated.roce().source());
        assertEquals("Tapetide", recent.marketCap().source());
        assertEquals("Tapetide", recent.peRatio().source());
    }

    private static NseDailyStats daily(int decemberDay) {
        NseDailyStats daily = new NseDailyStats();
        daily.setSymbol("TAC");
        daily.setTradeDate(LocalDate.of(2026, 12, decemberDay));
        daily.setClose(new BigDecimal("292.2"));
        daily.setPreviousClose(new BigDecimal("307.55"));
        daily.setMarketCap(new BigDecimal("6144171216"));
        daily.setPeRatio(new BigDecimal("21.59"));
        daily.setWeek52High(new BigDecimal("786"));
        daily.setWeek52Low(new BigDecimal("233.7"));
        return daily;
    }

    private TapetideProfile profile() {
        TapetideStockDataset saved = new TapetideStockDataset();
        saved.setSymbol("RELIANCE");
        saved.setUpdatedDate(SAVED);
        saved.setPayload("""
                {"data":{"company":{"name":"Reliance","stock_type":"EQUITY","pros":["Strong cash","Low debt"]},
                  "fundamentals":{"market_cap":100,"stock_pe":25,"roce":10},
                  "growth_metrics":{"Compounded Sales Growth":{"3 Years":"12%"}},
                  "quote":{"price":1200,"updated_at":"2026-11-20T10:00:00+00:00"}},
                 "ratings":{"data":{"buy":2,"hold":1,"total_ratings":3}}}
                """);
        return reader.read(saved).orElseThrow();
    }

    private static UpstoxStockQuote quote(String time) {
        UpstoxStockQuote quote = new UpstoxStockQuote();
        quote.setLastPrice(new BigDecimal("1320"));
        quote.setNetChange(new BigDecimal("20"));
        quote.setQuoteTimestamp(time);
        return quote;
    }

    private static UpstoxStockFundamentals ratios(LocalDateTime saved) {
        UpstoxStockFundamentals ratios = new UpstoxStockFundamentals();
        ratios.setPeRatio(new BigDecimal("19.5"));
        ratios.setSector("Refineries");
        ratios.setUpdatedDate(saved);
        return ratios;
    }
}
