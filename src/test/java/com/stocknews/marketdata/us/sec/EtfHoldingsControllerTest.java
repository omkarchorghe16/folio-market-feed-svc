package com.stocknews.marketdata.us.sec;

import com.stocknews.marketdata.us.sec.EtfHoldingsDtos.EtfCompany;
import com.stocknews.marketdata.us.sec.EtfHoldingsDtos.EtfHoldingsResponse;
import com.stocknews.marketdata.us.sec.EtfHoldingsDtos.EtfHoldingsRow;
import com.stocknews.marketdata.us.sec.EtfHoldingsDtos.EtfHoldingsStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EtfHoldingsController.class)
class EtfHoldingsControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EtfHoldingsService etfHoldingsService;

    @Test
    void answersWithTheCompaniesAndIgnoresTheFieldsOfOtherMarketRequests() throws Exception {
        when(etfHoldingsService.getHoldings(List.of("TEST"))).thenReturn(new EtfHoldingsResponse(
                List.of(new EtfHoldingsRow("TEST", EtfHoldingsStatus.READY, LocalDate.of(2026, 9, 30),
                        List.of(new EtfCompany("Chips Ltd", List.of("TICKER:CHIP"), new BigDecimal("7.25"),
                                "Semiconductors", new BigDecimal("5000000000"), null)))), List.of()));

        mockMvc.perform(post("/api/market/us/etf-holdings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symbols\":[\"TEST\"],\"details\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].status").value("READY"))
                .andExpect(jsonPath("$.rows[0].asOf").value("2026-09-30"))
                .andExpect(jsonPath("$.rows[0].companies[0].weightPercent").value(7.25))
                .andExpect(jsonPath("$.rows[0].companies[0].sector").value("Semiconductors"))
                .andExpect(jsonPath("$.refreshing").isEmpty());
    }

    @Test
    void refusesAnEmptyList() throws Exception {
        mockMvc.perform(post("/api/market/us/etf-holdings").contentType(MediaType.APPLICATION_JSON).content("{\"symbols\":[]}"))
                .andExpect(status().isBadRequest());
    }
}
