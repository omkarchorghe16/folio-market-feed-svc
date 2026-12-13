package com.stocknews.controller;

import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.MutualFundAnalysisDtos.AnalysesResponse;
import com.stocknews.dto.MutualFundAnalysisDtos.SubjectKind;
import com.stocknews.model.AiProvider;
import com.stocknews.mutualfund.MutualFundAnalysisService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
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

@WebMvcTest(MutualFundAnalysisController.class)
class MutualFundAnalysisControllerTest {
    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private MutualFundAnalysisService analysisService;

    private static AnalysesResponse empty(SubjectKind kind, String key, List<AiProvider> pending) {
        return new AnalysesResponse(kind, key, "Name", List.of(), pending, List.of(), List.of());
    }

    @Test
    void readsACategorysAnalyses() throws Exception {
        when(analysisService.getAnalyses(SubjectKind.CATEGORY, "equity-flexi-cap"))
                .thenReturn(empty(SubjectKind.CATEGORY, "equity-flexi-cap", List.of()));

        mockMvc.perform(get("/api/mutual-funds/analysis").param("kind", "CATEGORY").param("key", "equity-flexi-cap"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("CATEGORY"));
    }

    @Test
    void requestsAFundAnalysisWith202() throws Exception {
        when(analysisService.requestAnalysis(SubjectKind.FUND, "122639", AiProviderChoice.GROQ))
                .thenReturn(empty(SubjectKind.FUND, "122639", List.of(AiProvider.GROQ)));

        mockMvc.perform(post("/api/mutual-funds/analysis").param("kind", "FUND").param("key", "122639")
                        .param("provider", "GROQ"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.pending[0]").value("GROQ"));
    }

    @Test
    void rejectsABadKey() throws Exception {
        mockMvc.perform(post("/api/mutual-funds/analysis").param("kind", "FUND").param("key", "../x"))
                .andExpect(status().isBadRequest());
        verify(analysisService, never()).requestAnalysis(any(), any(), any());
    }
}
