package com.stocknews.controller;

import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.EtfAnalysesResponse;
import com.stocknews.dto.EtfAnalysisRequest;
import com.stocknews.dto.SectorAnalysesResponse.ProviderStatus;
import com.stocknews.etf.EtfAnalysisService;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EtfAnalysisController.class)
class EtfAnalysisControllerTest {
    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private EtfAnalysisService etfAnalysisService;

    private static EtfAnalysesResponse empty(String market, String symbol, List<AiProvider> pending) {
        return new EtfAnalysesResponse(market, symbol, List.of(), pending, List.of(),
                List.of(new ProviderStatus(AiProvider.GEMINI, true)));
    }

    @Test
    void readsTheSavedAnalysesOfAnEtfByItsTicker() throws Exception {
        when(etfAnalysisService.getAnalyses(SectorMarket.INDIA, "NIFTYBEES"))
                .thenReturn(empty("INDIA", "NIFTYBEES", List.of()));

        mockMvc.perform(get("/api/etfs/india/analysis").param("symbol", "NIFTYBEES"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.market").value("INDIA"))
                .andExpect(jsonPath("$.symbol").value("NIFTYBEES"))
                .andExpect(jsonPath("$.providers[0].configured").value(true));
    }

    @Test
    void acceptsARequestAndAsksGeminiThenGroqByDefault() throws Exception {
        EtfAnalysisRequest request = new EtfAnalysisRequest("SPY", "SPDR S&P 500 ETF Trust", List.of("S&P 500"));
        when(etfAnalysisService.requestAnalysis(SectorMarket.US, request, AiProviderChoice.AUTO))
                .thenReturn(empty("US", "SPY", List.of(AiProvider.GEMINI)));

        mockMvc.perform(post("/api/etfs/us/analysis").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symbol\":\"SPY\",\"name\":\"SPDR S&P 500 ETF Trust\",\"types\":[\"S&P 500\"]}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.pending[0]").value("GEMINI"));

        verify(etfAnalysisService).requestAnalysis(SectorMarket.US, request, AiProviderChoice.AUTO);
    }

    @Test
    void passesOnTheReasonARequestIsRefused() throws Exception {
        when(etfAnalysisService.requestAnalysis(any(), any(), any()))
                .thenThrow(new ResearchRejectedException(HttpStatus.TOO_MANY_REQUESTS, "Groq reached its free limit."));

        mockMvc.perform(post("/api/etfs/us/analysis").param("provider", "GROQ")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"symbol\":\"GLD\",\"types\":[]}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value("Groq reached its free limit."));
    }

    @Test
    void rejectsAMarketOrTickerThatIsNotValid() throws Exception {
        mockMvc.perform(get("/api/etfs/mars/analysis").param("symbol", "SPY")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/etfs/us/analysis").param("symbol", "S P Y")).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/etfs/us/analysis").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symbol\":\" \",\"types\":[]}")).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/etfs/us/analysis").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symbol\":\"SPY\",\"types\":[\"Gold<script>\"]}")).andExpect(status().isBadRequest());

        verify(etfAnalysisService, never()).requestAnalysis(any(), any(), any());
    }
}
