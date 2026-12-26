package com.stocknews.research;

import tools.jackson.databind.json.JsonMapper;
import com.stocknews.ai.AiApiCallRepository;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.stocknews.common.exception.ResearchRejectedException;
import com.stocknews.common.model.SectorMarket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ResearchNameCheckerTest {
    private SectorAnalysisClient gemini;
    private SectorAnalysisClient groq;
    private ResearchNameChecker checker;

    @BeforeEach
    void setUp() {
        gemini = mock(SectorAnalysisClient.class);
        groq = mock(SectorAnalysisClient.class);
        when(gemini.provider()).thenReturn(AiProvider.GEMINI);
        when(groq.provider()).thenReturn(AiProvider.GROQ);
        when(gemini.isConfigured()).thenReturn(true);
        when(groq.isConfigured()).thenReturn(true);
        checker = new ResearchNameChecker(List.of(gemini, groq), mock(AiApiCallRepository.class), JsonMapper.builderWithJackson2Defaults().build(),
                Clock.systemUTC());
    }

    private static SectorAnalysisAnswer verdict(boolean valid, String reason) {
        return new SectorAnalysisAnswer("m", "{\"valid\":" + valid + ",\"reason\":\"" + reason + "\"}");
    }

    @Test
    void acceptsARealSectorWithoutAskingTheSecondProvider() {
        when(gemini.fetchAnalysis(any())).thenReturn(verdict(true, "A real sector."));

        assertThatCode(() -> checker.requireRealName(SectorMarket.US, "Semiconductors", null)).doesNotThrowAnyException();
        verify(groq, never()).fetchAnalysis(any());
    }

    @Test
    void refusesGibberishWithAMessageAndNeverReachesTheAnalysis() {
        when(gemini.fetchAnalysis(any())).thenReturn(verdict(false, "That looks like random letters."));

        assertThatThrownBy(() -> checker.requireRealName(SectorMarket.INDIA, "ABCDXYZ", null))
                .isInstanceOfSatisfying(ResearchRejectedException.class, exception -> {
                    assertThat(exception.getStatus().value()).isEqualTo(422);
                    assertThat(exception.getMessage()).contains("\"ABCDXYZ\" is not a recognised sector")
                            .contains("random letters");
                });
        verify(groq, never()).fetchAnalysis(any());
    }

    @Test
    void asksAboutAnIndustryInsideItsSectorAndTheMarket() {
        when(gemini.fetchAnalysis(any())).thenReturn(verdict(true, "ok"));

        checker.requireRealName(SectorMarket.INDIA, "Private banks", "Banking");

        ArgumentCaptor<SectorAnalysisPrompt> prompt = ArgumentCaptor.forClass(SectorAnalysisPrompt.class);
        verify(gemini).fetchAnalysis(prompt.capture());
        assertThat(prompt.getValue().request()).contains("Private banks").contains("industry of the Banking sector")
                .contains("India");
    }

    @Test
    void fallsBackToGroqWhenGeminiFails() {
        when(gemini.fetchAnalysis(any())).thenThrow(new AiProviderException("Gemini is busy"));
        when(groq.fetchAnalysis(any())).thenReturn(verdict(true, "ok"));

        assertThatCode(() -> checker.requireRealName(SectorMarket.US, "Banking", null)).doesNotThrowAnyException();
    }

    @Test
    void doesNotSaveANameNobodyCouldCheck() {
        when(gemini.fetchAnalysis(any())).thenThrow(new AiProviderException("Gemini is busy"));
        when(groq.isConfigured()).thenReturn(false);

        assertThatThrownBy(() -> checker.requireRealName(SectorMarket.US, "Banking", null))
                .isInstanceOfSatisfying(ResearchRejectedException.class, exception -> {
                    assertThat(exception.getStatus().value()).isEqualTo(503);
                    assertThat(exception.getMessage()).contains("could not be checked");
                });
    }

    @Test
    void anAnswerWithoutAVerdictCountsAsAFailure() {
        when(gemini.fetchAnalysis(any())).thenReturn(new SectorAnalysisAnswer("m", "{}"));
        when(groq.fetchAnalysis(any())).thenReturn(verdict(false, "No."));

        assertThatThrownBy(() -> checker.requireRealName(SectorMarket.US, "xx", null))
                .isInstanceOfSatisfying(ResearchRejectedException.class, exception ->
                        assertThat(exception.getStatus().value()).isEqualTo(422));
    }
}
