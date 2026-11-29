package com.stocknews.controller;

import com.stocknews.dto.MarketValue;
import com.stocknews.dto.UsMarketResponse;
import com.stocknews.dto.UsMarketRow;
import com.stocknews.us.market.UsMarketDataService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UsMarketDataController.class)
class UsMarketDataControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UsMarketDataService usMarketDataService;

    @Test
    void returnsValuesWithSourceAndTimeAndLeavesOutMissingOnes() throws Exception {
        UsMarketRow row = UsMarketRow.builder()
                .symbol("AAPL")
                .price(new MarketValue<>(new BigDecimal("358.54"), "Finnhub", Instant.parse("2026-11-29T07:00:00Z")))
                .build();
        when(usMarketDataService.getMarketData(List.of("AAPL"), false))
                .thenReturn(new UsMarketResponse(List.of(row), List.of("AAPL")));

        mockMvc.perform(post("/api/market/us").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symbols\":[\"AAPL\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].price.value").value(358.54))
                .andExpect(jsonPath("$.rows[0].price.source").value("Finnhub"))
                .andExpect(jsonPath("$.rows[0].price.asOf").value("2026-11-29T07:00:00Z"))
                .andExpect(jsonPath("$.rows[0].sector").doesNotExist())
                .andExpect(jsonPath("$.refreshing[0]").value("AAPL"));
    }

    @Test
    void rejectsAnEmptySymbolList() throws Exception {
        mockMvc.perform(post("/api/market/us").contentType(MediaType.APPLICATION_JSON).content("{\"symbols\":[]}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(usMarketDataService);
    }
}
