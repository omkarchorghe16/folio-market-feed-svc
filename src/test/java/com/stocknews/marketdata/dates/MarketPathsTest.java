package com.stocknews.marketdata.dates;

import com.stocknews.common.model.SectorMarket;
import com.stocknews.marketdata.dates.StockDate.Kind;
import com.stocknews.marketdata.dates.StockDatesDtos.StockDatesItem;
import com.stocknews.marketdata.dates.StockDatesDtos.StockDatesResponse;
import com.stocknews.marketdata.history.PriceHistoryController;
import com.stocknews.marketdata.history.PriceHistoryDtos.PriceHistoryResponse;
import com.stocknews.marketdata.history.PriceHistoryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({StockDatesController.class, PriceHistoryController.class})
class MarketPathsTest {
    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private StockDatesService stockDatesService;

    @MockitoBean
    private PriceHistoryService priceHistoryService;

    @Test
    void answersPerMarketAndRefusesOthers() throws Exception {
        when(stockDatesService.getDates(SectorMarket.INDIA, List.of("M&M"))).thenReturn(new StockDatesResponse(
                List.of(new StockDatesItem("M&M", true, List.of(
                        new StockDate(Kind.RESULTS, LocalDate.of(2027, 1, 2), "Financial Results", false)))), List.of()));
        when(priceHistoryService.getHistories(SectorMarket.US, List.of("INDEX")))
                .thenReturn(new PriceHistoryResponse(List.of(), List.of("INDEX")));

        mvc.perform(post("/api/market/india/dates").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symbols\":[\"M&M\"],\"details\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].isKnown").value(true))
                .andExpect(jsonPath("$.rows[0].dates[0].date").value("2027-01-02"))
                .andExpect(jsonPath("$.rows[0].dates[0].isExpected").value(false));
        mvc.perform(post("/api/market/us/history").contentType(MediaType.APPLICATION_JSON).content("{\"symbols\":[\"INDEX\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.refreshing[0]").value("INDEX"));
        mvc.perform(post("/api/market/uk/history").contentType(MediaType.APPLICATION_JSON).content("{\"symbols\":[\"A\"]}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/market/us/dates").contentType(MediaType.APPLICATION_JSON).content("{\"symbols\":[\"../x\"]}"))
                .andExpect(status().isBadRequest());
    }
}
