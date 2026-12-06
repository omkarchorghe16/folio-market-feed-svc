package com.stocknews.controller;

import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.IpoAnalysesResponse;
import com.stocknews.dto.SectorAnalysesResponse.ProviderStatus;
import com.stocknews.exception.ResearchRejectedException;
import com.stocknews.ipo.IpoAnalysisService;
import com.stocknews.model.AiProvider;
import com.stocknews.model.SectorMarket;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IpoAnalysisController.class)
class IpoAnalysisControllerTest {
    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private IpoAnalysisService ipoAnalysisService;

    private static IpoAnalysesResponse empty(SectorMarket market, String id, List<AiProvider> pending) {
        return new IpoAnalysesResponse(market, id, List.of(), pending, List.of(),
                List.of(new ProviderStatus(AiProvider.GEMINI, true)));
    }

    @Test
    void readsTheSavedAnalysesOfAnIndiaIpo() throws Exception {
        when(ipoAnalysisService.getAnalyses(SectorMarket.INDIA, "acme-ipo"))
                .thenReturn(empty(SectorMarket.INDIA, "acme-ipo", List.of()));

        mockMvc.perform(get("/api/ipo/india/acme-ipo/analysis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.market").value("INDIA"))
                .andExpect(jsonPath("$.id").value("acme-ipo"))
                .andExpect(jsonPath("$.providers[0].configured").value(true));
    }

    @Test
    void acceptsARequestAndAsksGeminiThenGroqByDefault() throws Exception {
        when(ipoAnalysisService.requestAnalysis(SectorMarket.US, "ACME", AiProviderChoice.AUTO))
                .thenReturn(empty(SectorMarket.US, "ACME", List.of(AiProvider.GEMINI)));

        mockMvc.perform(post("/api/ipo/us/ACME/analysis"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.pending[0]").value("GEMINI"));

        verify(ipoAnalysisService).requestAnalysis(SectorMarket.US, "ACME", AiProviderChoice.AUTO);
    }

    @Test
    void passesOnTheReasonARequestIsRefused() throws Exception {
        when(ipoAnalysisService.requestAnalysis(SectorMarket.US, "ACME", AiProviderChoice.GROQ))
                .thenThrow(new ResearchRejectedException(HttpStatus.TOO_MANY_REQUESTS, "Groq reached its free limit."));

        mockMvc.perform(post("/api/ipo/us/ACME/analysis").param("provider", "GROQ"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value("Groq reached its free limit."));
    }

    @Test
    void rejectsAMarketOrIdThatIsNotValid() throws Exception {
        mockMvc.perform(get("/api/ipo/mars/acme/analysis")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/ipo/us/a%20b/analysis")).andExpect(status().isBadRequest());
    }
}
