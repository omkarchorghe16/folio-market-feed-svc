package com.stocknews.marketdata.us.market;

import com.stocknews.marketdata.symbols.ListedSymbolRow;
import com.stocknews.marketdata.us.alphavantage.AlphaVantageOverview;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketData;
import com.stocknews.marketdata.us.fmp.FmpProperties;
import com.stocknews.marketdata.us.fmp.FmpStockProfile;
import com.stocknews.marketdata.us.twelvedata.TwelveDataQuote;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class UsMarketDataMergerTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 29, 12, 0);

    private final UsMarketDataMerger merger = new UsMarketDataMerger(new FmpProperties(), JsonMapper.builderWithJackson2Defaults().build());

    @Test
    void takesPriceAndRatiosFromFinnhubAndCompanyDetailsFromFmp() {
        UsMarketRow row = merger.merge("AAPL", saved(finnhub("310", NOW), fmp("300", NOW.minusDays(3))));

        assertEquals(new BigDecimal("310"), row.price().value());
        assertEquals("Finnhub", row.price().source());
        assertEquals("Finnhub", row.peRatio().source());
        assertEquals("FMP", row.marketCap().source());
        assertEquals("Technology", row.sector().value());
    }

    @Test
    void usesTheFmpPriceWhenItWasSavedLater() {
        UsMarketRow row = merger.merge("AAPL", saved(finnhub("310", NOW.minusDays(10)), fmp("300", NOW)));

        assertEquals("FMP", row.price().source());
        assertNull(row.dayHigh());
    }

    @Test
    void worksWithOneProviderOnly() {
        UsMarketRow onlyFmp = merger.merge("AAPL", saved(null, fmp("300", NOW)));
        UsMarketRow onlyFinnhub = merger.merge("AAPL", saved(finnhub("310", NOW), null));

        assertEquals("FMP", onlyFmp.price().source());
        assertEquals("Finnhub", onlyFinnhub.marketCap().source());
        assertNull(onlyFinnhub.sector());
    }

    @Test
    void returnsTheOtherCompanyFactsIncludingThoseOnlyInTheSavedPayload() {
        FmpStockProfile saved = fmp("300", NOW);
        saved.setCeo("Example Person");
        saved.setRawPayload("{\"averageVolume\":45000000,\"image\":\"https://example.test/logo.png\"}");

        UsMarketRow row = merger.merge("AAPL", saved(null, saved));

        assertEquals("Example Person", row.company().value().ceo());
        assertEquals(45_000_000L, row.company().value().averageVolume());
        assertEquals("https://example.test/logo.png", row.company().value().image());
        assertEquals("FMP", row.company().source());
    }

    @Test
    void takesTheYearRangeFromFmpWhenFinnhubHasNone() {
        FmpStockProfile profile = fmp("300", NOW);
        profile.setPriceRange("59.63-95.2");

        UsMarketRow row = merger.merge("AAPL", saved(finnhub("310", NOW), profile));

        assertEquals(new BigDecimal("59.63"), row.week52Low().value());
        assertEquals(new BigDecimal("95.2"), row.week52High().value());
        assertEquals("FMP", row.week52High().source());
    }

    @Test
    void theReserveTakesOverAPriceOnlyWhenTheOthersAreHoursOlder() {
        TwelveDataQuote quote = quote();

        UsMarketRow outage = merger.merge("AAPL",
                new UsSavedMarketData(finnhub("310", NOW.minusHours(7)), null, quote, null, null));
        UsMarketRow normal = merger.merge("AAPL",
                new UsSavedMarketData(finnhub("310", NOW.minusHours(5)), null, quote, null, null));

        assertEquals("Twelve Data", outage.price().source());
        assertEquals(new BigDecimal("341"), outage.open().value());
        assertEquals("Finnhub", normal.price().source());
        assertEquals("Finnhub", normal.dayHigh().source());
        assertEquals("Twelve Data", normal.volume().source());
        assertEquals(new BigDecimal("360"), normal.week52High().value());
    }

    @Test
    void alphaVantageFillsOnlyMissingCompanyFigures() {
        AlphaVantageOverview overview = new AlphaVantageOverview();
        overview.setCurrency("USD");
        overview.setSector("CONSUMER CYCLICAL");
        overview.setCountry("USA");
        overview.setMarketCapitalization(new BigDecimal("5000"));
        overview.setEps(new BigDecimal("7"));
        overview.setPeRatio(new BigDecimal("30"));
        UsSavedMarketData saved = new UsSavedMarketData(finnhub("310", NOW), null, null, overview, null);

        UsMarketRow row = merger.merge("AAPL", saved);
        overview.setCurrency("TWD");
        UsMarketRow foreign = merger.merge("AAPL", saved);

        assertEquals("Finnhub", row.marketCap().source());
        assertEquals("Finnhub", row.peRatio().source());
        assertEquals("Consumer Cyclical", row.sector().value());
        assertEquals("US", row.country().value());
        assertEquals("Alpha Vantage", row.eps().source());
        assertNull(foreign.eps());
    }

    @Test
    void theSymbolListNamesAnEtfNoProviderDescribes() {
        UsMarketRow row = merger.merge("SPY", new UsSavedMarketData(finnhub("600", NOW), null, null, null,
                new ListedSymbolRow("SPY", "SPDR S&P 500 ETF Trust", true, "NYSE Arca", null, null)));

        assertEquals(true, row.etf().value());
        assertEquals("SPDR S&P 500 ETF Trust", row.companyName().value());
    }

    private static UsSavedMarketData saved(FinnhubMarketData finnhub, FmpStockProfile fmp) {
        return new UsSavedMarketData(finnhub, fmp, null, null, null);
    }

    private static TwelveDataQuote quote() {
        TwelveDataQuote quote = new TwelveDataQuote();
        quote.setPrice(new BigDecimal("345"));
        quote.setOpen(new BigDecimal("341"));
        quote.setVolume(12_000_000L);
        quote.setWeek52High(new BigDecimal("360"));
        quote.setUpdatedDate(NOW);
        return quote;
    }

    private static FinnhubMarketData finnhub(String price, LocalDateTime saved) {
        FinnhubMarketData row = new FinnhubMarketData();
        row.setPrice(new BigDecimal(price));
        row.setDayHigh(new BigDecimal("320"));
        row.setPeRatio(new BigDecimal("39"));
        row.setMarketCap(new BigDecimal("1000"));
        row.setUpdatedDate(saved);
        row.setDetailsUpdatedDate(saved);
        return row;
    }

    private static FmpStockProfile fmp(String price, LocalDateTime saved) {
        FmpStockProfile row = new FmpStockProfile();
        row.setPrice(new BigDecimal(price));
        row.setMarketCap(new BigDecimal("2000"));
        row.setPeRatio(new BigDecimal("38"));
        row.setSector("Technology");
        row.setUpdatedDate(saved);
        return row;
    }
}
