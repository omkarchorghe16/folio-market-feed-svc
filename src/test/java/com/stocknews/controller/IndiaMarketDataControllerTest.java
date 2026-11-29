package com.stocknews.controller;

import com.stocknews.dto.IndiaMarketResponse;
import com.stocknews.dto.IndiaMarketRow;
import com.stocknews.dto.MarketValue;
import com.stocknews.india.market.IndiaMarketDataService;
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

@WebMvcTest(IndiaMarketDataController.class)
class IndiaMarketDataControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IndiaMarketDataService indiaMarketDataService;

    @Test
    void acceptsAnAmpersandSymbolAndReturnsValuesWithTheirSource() throws Exception {
        IndiaMarketRow row = IndiaMarketRow.builder()
                .symbol("M&M")
                .price(new MarketValue<>(new BigDecimal("3000"), "Upstox", Instant.parse("2026-11-27T10:00:00Z")))
                .build();
        when(indiaMarketDataService.getMarketData(List.of("M&M"), true))
                .thenReturn(new IndiaMarketResponse(List.of(row), List.of()));

        mockMvc.perform(post("/api/market/india").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symbols\":[\"M&M\"],\"details\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].price.source").value("Upstox"))
                .andExpect(jsonPath("$.rows[0].sector").doesNotExist());
    }

    @Test
    void rejectsASymbolWithOtherCharacters() throws Exception {
        mockMvc.perform(post("/api/market/india").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symbols\":[\"A/B\"]}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(indiaMarketDataService);
    }
}
