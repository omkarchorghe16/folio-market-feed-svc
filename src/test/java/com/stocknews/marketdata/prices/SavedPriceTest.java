package com.stocknews.marketdata.prices;

import com.stocknews.common.model.SectorMarket;
import com.stocknews.marketdata.india.nse.NseDailyStats;
import com.stocknews.marketdata.india.nse.NseDailyStatsRepository;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketData;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SavedPriceController.class)
@Import(SavedPriceService.class)
class SavedPriceTest {
    @Autowired
    private MockMvc mvc;
    @Autowired
    private SavedPriceService savedPriceService;
    @MockitoBean
    private FinnhubMarketDataRepository finnhubMarketDataRepository;
    @MockitoBean
    private NseDailyStatsRepository nseDailyStatsRepository;

    @Test
    void worksOutTheChangeOfAnIndianSymbolFromTheDailyFile() throws Exception {
        NseDailyStats rising = daily("SAMPLEBEES", "102.5", "100");
        NseDailyStats isNew = daily("NEWBEES", "50", null);
        NseDailyStats withoutPrice = daily("EMPTYBEES", null, "10");
        when(nseDailyStatsRepository.findAllById(List.of("SAMPLEBEES", "NEWBEES", "EMPTYBEES")))
                .thenReturn(List.of(rising, isNew, withoutPrice));

        mvc.perform(post("/api/market/india/saved-prices").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symbols\":[\"samplebees\",\"NEWBEES\",\"EMPTYBEES\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].price").value(102.5))
                .andExpect(jsonPath("$[0].changePercentage").value(2.5))
                .andExpect(jsonPath("$[0].priceDate").value("2027-01-01"))
                .andExpect(jsonPath("$[1].changePercentage").doesNotExist());
    }

    @Test
    void givesAUsPriceTheDayOfTheExchangeAndLeavesOutOneWithoutATime() {
        FinnhubMarketData late = quote("AAA", "10");
        // 20:30 in New York is already the next day in UTC.
        late.setQuoteTime(Instant.parse("2026-12-31T01:30:00Z").getEpochSecond());
        when(finnhubMarketDataRepository.findAllBySymbolIn(List.of("AAA", "BBB"))).thenReturn(List.of(late, quote("BBB", "5")));

        assertThat(savedPriceService.listSavedPrices(SectorMarket.US, List.of("AAA", "BBB", "aaa"))).containsExactly(
                new SavedPrice("AAA", new BigDecimal("10"), new BigDecimal("1.5"), LocalDate.of(2026, 12, 30)));
    }

    @Test
    void refusesAnotherMarketAndAnEmptyList() throws Exception {
        mvc.perform(post("/api/market/uk/saved-prices").contentType(MediaType.APPLICATION_JSON).content("{\"symbols\":[\"A\"]}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/market/us/saved-prices").contentType(MediaType.APPLICATION_JSON).content("{\"symbols\":[]}"))
                .andExpect(status().isBadRequest());
    }

    private static NseDailyStats daily(String symbol, String close, String previous) {
        NseDailyStats stats = new NseDailyStats();
        stats.setSymbol(symbol);
        stats.setTradeDate(LocalDate.of(2027, 1, 1));
        stats.setClose(close == null ? null : new BigDecimal(close));
        stats.setPreviousClose(previous == null ? null : new BigDecimal(previous));
        return stats;
    }

    private static FinnhubMarketData quote(String symbol, String price) {
        FinnhubMarketData quote = new FinnhubMarketData();
        quote.setSymbol(symbol);
        quote.setPrice(new BigDecimal(price));
        quote.setChangePercentage(new BigDecimal("1.5"));
        return quote;
    }
}
