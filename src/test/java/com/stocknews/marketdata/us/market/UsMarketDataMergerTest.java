package com.stocknews.marketdata.us.market;

import com.stocknews.marketdata.us.finnhub.FinnhubMarketData;
import com.stocknews.marketdata.us.fmp.FmpProperties;
import com.stocknews.marketdata.us.fmp.FmpStockProfile;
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
        UsMarketRow row = merger.merge("AAPL", finnhub("310", NOW), fmp("300", NOW.minusDays(3)));

        assertEquals(new BigDecimal("310"), row.price().value());
        assertEquals("Finnhub", row.price().source());
        assertEquals("Finnhub", row.peRatio().source());
        assertEquals("FMP", row.marketCap().source());
        assertEquals("Technology", row.sector().value());
    }

    @Test
    void usesTheFmpPriceWhenItWasSavedLater() {
        UsMarketRow row = merger.merge("AAPL", finnhub("310", NOW.minusDays(10)), fmp("300", NOW));

        assertEquals("FMP", row.price().source());
        assertNull(row.dayHigh());
    }

    @Test
    void worksWithOneProviderOnly() {
        UsMarketRow onlyFmp = merger.merge("AAPL", null, fmp("300", NOW));
        UsMarketRow onlyFinnhub = merger.merge("AAPL", finnhub("310", NOW), null);

        assertEquals("FMP", onlyFmp.price().source());
        assertEquals("Finnhub", onlyFinnhub.marketCap().source());
        assertNull(onlyFinnhub.sector());
    }

    @Test
    void returnsTheOtherCompanyFactsIncludingThoseOnlyInTheSavedPayload() {
        FmpStockProfile saved = fmp("300", NOW);
        saved.setCeo("Example Person");
        saved.setRawPayload("{\"averageVolume\":45000000,\"image\":\"https://example.test/logo.png\"}");

        UsMarketRow row = merger.merge("AAPL", null, saved);

        assertEquals("Example Person", row.company().value().ceo());
        assertEquals(45_000_000L, row.company().value().averageVolume());
        assertEquals("https://example.test/logo.png", row.company().value().image());
        assertEquals("FMP", row.company().source());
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
