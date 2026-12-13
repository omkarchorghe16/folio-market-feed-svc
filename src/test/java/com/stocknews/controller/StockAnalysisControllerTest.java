package com.stocknews.controller;

import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.StockAnalysesResponse;
import com.stocknews.dto.StockAnalysisRequest;
import com.stocknews.dto.SectorAnalysesResponse.ProviderStatus;
import com.stocknews.stock.StockAnalysisService;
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

@WebMvcTest(StockAnalysisController.class)
class StockAnalysisControllerTest {
    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private StockAnalysisService stockAnalysisService;

    private static StockAnalysesResponse empty(String market, String symbol, List<AiProvider> pending) {
        return new StockAnalysesResponse(market, symbol, List.of(), pending, List.of(),
                List.of(new ProviderStatus(AiProvider.GEMINI, true)));
    }

    @Test
    void readsTheSavedAnalysesOfAStockByItsTicker() throws Exception {
        when(stockAnalysisService.getAnalyses(SectorMarket.INDIA, "RELIANCE"))
                .thenReturn(empty("INDIA", "RELIANCE", List.of()));

        mockMvc.perform(get("/api/stocks/india/analysis").param("symbol", "RELIANCE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.market").value("INDIA"))
                .andExpect(jsonPath("$.symbol").value("RELIANCE"))
                .andExpect(jsonPath("$.providers[0].configured").value(true));
    }

    @Test
    void acceptsARequestAndAsksGeminiThenGroqByDefault() throws Exception {
        StockAnalysisRequest request = new StockAnalysisRequest("AAPL", "Apple Inc.", "Technology", "Consumer Electronics");
        when(stockAnalysisService.requestAnalysis(SectorMarket.US, request, AiProviderChoice.AUTO))
                .thenReturn(empty("US", "AAPL", List.of(AiProvider.GEMINI)));

        mockMvc.perform(post("/api/stocks/us/analysis").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symbol\":\"AAPL\",\"name\":\"Apple Inc.\",\"sector\":\"Technology\",\"industry\":\"Consumer Electronics\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.pending[0]").value("GEMINI"));

        verify(stockAnalysisService).requestAnalysis(SectorMarket.US, request, AiProviderChoice.AUTO);
    }

    @Test
    void passesOnTheReasonARequestIsRefused() throws Exception {
        when(stockAnalysisService.requestAnalysis(any(), any(), any()))
                .thenThrow(new ResearchRejectedException(HttpStatus.TOO_MANY_REQUESTS, "Groq reached its free limit."));

        mockMvc.perform(post("/api/stocks/us/analysis").param("provider", "GROQ")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"symbol\":\"MSFT\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value("Groq reached its free limit."));
    }

    @Test
    void rejectsAMarketOrTickerThatIsNotValid() throws Exception {
        mockMvc.perform(get("/api/stocks/mars/analysis").param("symbol", "AAPL")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/stocks/us/analysis").param("symbol", "A A P L")).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/stocks/us/analysis").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symbol\":\" \"}")).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/stocks/us/analysis").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symbol\":\"AAPL\",\"name\":\"Apple<script>\"}")).andExpect(status().isBadRequest());

        verify(stockAnalysisService, never()).requestAnalysis(any(), any(), any());
    }
}
