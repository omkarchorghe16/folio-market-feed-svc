package com.stocknews.research;

import com.stocknews.common.model.SectorMarket;
import com.stocknews.marketdata.india.nse.NseSymbol;
import com.stocknews.marketdata.india.nse.NseSymbolService;
import com.stocknews.marketdata.india.nse.NseSymbolType;
import com.stocknews.marketdata.us.nasdaq.NasdaqSymbol;
import com.stocknews.marketdata.us.nasdaq.NasdaqSymbolService;
import com.stocknews.marketdata.us.nasdaq.NasdaqSymbolType;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TickerCheckerTest {
    private final NasdaqSymbolService nasdaqSymbolService = mock(NasdaqSymbolService.class);
    private final NseSymbolService nseSymbolService = mock(NseSymbolService.class);
    private final TickerChecker tickerChecker = new TickerChecker(nasdaqSymbolService, nseSymbolService);

    private static SectorAnalysisContent companies(String json) {
        return new SectorAnalysisParser(JsonMapper.builderWithJackson2Defaults().build())
                .parse("{\"summary\":\"s\",\"companies\":" + json + "}");
    }

    private static NasdaqSymbol listed(String symbol, String name) {
        return new NasdaqSymbol(symbol, name, NasdaqSymbolType.EQUITY, "NASDAQ");
    }

    @Test
    void tellsAMatchAnotherCompanyAndAnUnlistedTickerApart() {
        when(nasdaqSymbolService.search(null, null, null)).thenReturn(List.of(
                listed("GFS", "GlobalFoundries Inc. - Ordinary Share"), listed("SKYW", "SkyWest, Inc. - Common Stock"),
                listed("BRK.B", "Berkshire Hathaway Inc. New Common Stock")));

        List<TickerCheck> checks = tickerChecker.checkTickers(SectorMarket.US, companies("""
                [{"name":"GlobalFoundries Inc.","symbol":"NASDAQ: gfs"},
                 {"name":"SkyWater Technology","symbol":"SKYW"},
                 {"name":"Berkshire Hathaway","symbol":"BRK-B"},
                 {"name":"Nobody","symbol":"ZZZZ"},
                 {"name":"Private Co","symbol":"Private"}]
                """));

        assertEquals(List.of(TickerCheck.Status.MATCH, TickerCheck.Status.OTHER_COMPANY, TickerCheck.Status.MATCH,
                TickerCheck.Status.NOT_LISTED), checks.stream().map(TickerCheck::status).toList());
        assertEquals("SkyWest, Inc.", checks.get(1).listedName());
    }

    @Test
    void checksIndianCompaniesAgainstTheNseList() {
        when(nseSymbolService.search(null, null, null)).thenReturn(List.of(
                new NseSymbol("TCS", "Tata Consultancy Services Limited", NseSymbolType.EQUITY, "EQ", "x", "NSE")));

        List<TickerCheck> checks = tickerChecker.checkTickers(SectorMarket.INDIA, companies("""
                [{"name":"TCS","symbol":"TCS.NS"},{"name":"TCS","symbol":"TCS:NSE"},
                 {"name":"TCS","symbol":"NSE:TCS"},{"name":"TCS","symbol":"TCS (NSE)"}]
                """));

        assertEquals(4, checks.size());
        assertTrue(checks.stream().allMatch(check -> check.status() == TickerCheck.Status.MATCH));
    }

    @Test
    void checksNothingWithoutADownloadedList() {
        when(nasdaqSymbolService.search(null, null, null))
                .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "not downloaded"));

        assertTrue(tickerChecker.checkTickers(SectorMarket.US,
                companies("[{\"name\":\"Apple\",\"symbol\":\"AAPL\"}]")).isEmpty());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Amazon|Amazon.com, Inc. - Common Stock|true",
        "JPMorgan Chase|JP Morgan Chase & Co. Common Stock|true",
        "Texas Instruments Inc.|Texas Instruments Incorporated - Common Stock|true",
        "Taiwan Semiconductor (TSMC)|Taiwan Semiconductor Manufacturing Company Ltd.|true",
        "L&T|Larsen & Toubro Limited|true",
        "State Bank of India|State Bank of India|true",
        "SBI|State Bank of India|true",
        "IRCTC|Indian Railway Catering And Tourism Corporation Limited|true",
        "Marvell Technology Group Ltd.|Marvell Technology, Inc. - Common Stock|true",
        "SkyWater Technology Inc.|SkyWest, Inc. - Common Stock|false",
        "HDFC Bank|HDFC Asset Management Company Limited|false",
        "Tata Motors|Tata Steel Limited|false"
    })
    void comparesNames(String written, String listedName, boolean isSame) {
        assertEquals(isSame, CompanyNames.areSame(written, listedName));
    }
}
