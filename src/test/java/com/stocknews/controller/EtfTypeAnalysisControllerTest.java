package com.stocknews.controller;

import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.EtfTypeAnalysesResponse;
import com.stocknews.dto.SectorAnalysesResponse.ProviderStatus;
import com.stocknews.etf.EtfTypeAnalysisService;
import com.stocknews.exception.ResearchRejectedException;
import com.stocknews.model.AiProvider;
import com.stocknews.model.SectorMarket;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EtfTypeAnalysisController.class)
class EtfTypeAnalysisControllerTest {
    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private EtfTypeAnalysisService etfTypeAnalysisService;

    private static EtfTypeAnalysesResponse empty(SectorMarket market, String name, List<AiProvider> pending) {
        return new EtfTypeAnalysesResponse(market, name, List.of(), pending, List.of(),
                List.of(new ProviderStatus(AiProvider.GEMINI, true)));
    }

    @Test
    void readsTheSavedAnalysesOfATypeByItsName() throws Exception {
        when(etfTypeAnalysisService.getAnalyses(SectorMarket.INDIA, "Banking (Nifty Bank / Top 10 Banks)"))
                .thenReturn(empty(SectorMarket.INDIA, "Banking (Nifty Bank / Top 10 Banks)", List.of()));

        mockMvc.perform(get("/api/etf-types/india/analysis").param("name", "Banking (Nifty Bank / Top 10 Banks)"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.market").value("INDIA"))
                .andExpect(jsonPath("$.name").value("Banking (Nifty Bank / Top 10 Banks)"))
                .andExpect(jsonPath("$.providers[0].configured").value(true));
    }

    @Test
    void acceptsARequestWithTheTickersAndAsksGeminiThenGroqByDefault() throws Exception {
        when(etfTypeAnalysisService.requestAnalysis(SectorMarket.US, "S&P 500", List.of("SPY", "IVV"),
                AiProviderChoice.AUTO)).thenReturn(empty(SectorMarket.US, "S&P 500", List.of(AiProvider.GEMINI)));

        mockMvc.perform(post("/api/etf-types/us/analysis").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"S&P 500\",\"symbols\":[\"SPY\",\"IVV\"]}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.pending[0]").value("GEMINI"));

        verify(etfTypeAnalysisService).requestAnalysis(SectorMarket.US, "S&P 500", List.of("SPY", "IVV"),
                AiProviderChoice.AUTO);
    }

    @Test
    void passesOnTheReasonARequestIsRefused() throws Exception {
        when(etfTypeAnalysisService.requestAnalysis(SectorMarket.US, "Gold", List.of(), AiProviderChoice.GROQ))
                .thenThrow(new ResearchRejectedException(HttpStatus.TOO_MANY_REQUESTS, "Groq reached its free limit."));

        mockMvc.perform(post("/api/etf-types/us/analysis").param("provider", "GROQ")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Gold\",\"symbols\":[]}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value("Groq reached its free limit."));
    }

    @Test
    void rejectsAMarketNameOrTickerThatIsNotValid() throws Exception {
        mockMvc.perform(get("/api/etf-types/mars/analysis").param("name", "Gold")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/etf-types/us/analysis").param("name", "Gold<script>")).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/etf-types/us/analysis").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Gold\",\"symbols\":[\"a b\"]}")).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/etf-types/us/analysis").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\" \",\"symbols\":[]}")).andExpect(status().isBadRequest());

        verify(etfTypeAnalysisService, never()).requestAnalysis(any(), any(), any(), any());
    }
}
