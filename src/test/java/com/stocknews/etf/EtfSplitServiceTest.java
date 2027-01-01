package com.stocknews.etf;

import com.stocknews.ai.AiApiCallRepository;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderChoice;
import com.stocknews.ai.AiRequestRunner;
import com.stocknews.ai.ResearchProperties;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.stocknews.common.exception.ResearchRejectedException;
import com.stocknews.common.model.SectorMarket;
import com.stocknews.etf.EtfAnalysisContent.Weight;
import com.stocknews.etf.EtfSplitDtos.EtfName;
import com.stocknews.etf.EtfSplitDtos.EtfSplitRow;
import com.stocknews.etf.EtfSplitDtos.EtfSplitSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EtfSplitServiceTest {
    private static final Instant YESTERDAY = Instant.parse("2026-12-30T10:00:00Z");

    private final ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults().build();
    private final EtfSplitRepository splits = mock(EtfSplitRepository.class);
    private final EtfAnalysisRepository analyses = mock(EtfAnalysisRepository.class);
    private final SectorAnalysisClient gemini = mock(SectorAnalysisClient.class);
    private final List<EtfSplit> table = new ArrayList<>();
    private EtfSplitService service;

    @BeforeEach
    void setUp() {
        when(gemini.provider()).thenReturn(AiProvider.GEMINI);
        when(gemini.isConfigured()).thenReturn(true);
        when(splits.findByMarketAndSymbolIn(eq(SectorMarket.US), any())).thenAnswer(call -> List.copyOf(table));
        when(splits.saveAll(anyList())).thenAnswer(call -> {
            List<EtfSplit> saved = call.getArgument(0);
            saved.stream().filter(split -> !table.contains(split)).forEach(table::add);
            return saved;
        });
        service = new EtfSplitService(splits, analyses, new EtfSplitPromptFactory(mapper),
                new AiRequestRunner(List.of(gemini), mock(AiApiCallRepository.class), new ResearchProperties()), mapper);
    }

    private static EtfAnalysis analysis(String symbol, String content) {
        EtfAnalysis analysis = new EtfAnalysis();
        analysis.setMarket(SectorMarket.US);
        analysis.setSymbol(symbol);
        analysis.setProvider(AiProvider.GROQ);
        analysis.setGeneratedAt(YESTERDAY);
        analysis.setContent(content);
        return analysis;
    }

    @Test
    void worksASplitOutFromTheSavedAnalysisWithoutAskingTheAi() {
        when(analyses.findByMarketAndSymbolIn(SectorMarket.US, List.of("CHIPS", "FEW", "NONE"))).thenReturn(List.of(
                analysis("CHIPS", """
                        {"stocks":[{"name":"A","capSize":"LARGE","sector":"Chips","weightPercent":60},
                                   {"name":"B","capSize":"SMALL","sector":"Chips","weightPercent":20},
                                   {"name":"C","capSize":"","sector":"Chips","weightPercent":5}],"sectors":[]}"""),
                // The ten largest of hundreds say little about the whole fund.
                analysis("FEW", """
                        {"stocks":[{"name":"A","capSize":"LARGE","weightPercent":30}],"sectors":[{"name":"Energy","percent":100}]}""")));

        List<EtfSplitRow> rows = service.getSplits(SectorMarket.US, List.of("chips", "FEW", "NONE")).rows();

        assertEquals(List.of(new EtfSplitRow("CHIPS", EtfSplitSource.ANALYSIS, AiProvider.GROQ, YESTERDAY,
                List.of(new Weight("LARGE", 75.0), new Weight("SMALL", 25.0)), List.of(new Weight("Chips", 100.0)))), rows);
        verify(gemini, never()).fetchAnalysis(any());
    }

    @Test
    void asksForAllInOneRequestAndSavesOnlyWhatTheAiKnows() {
        when(gemini.fetchAnalysis(any())).thenReturn(new SectorAnalysisAnswer("model", """
                {"etfs":[
                  {"symbol":"new","isKnown":true,"sizes":[{"name":"LARGE","percent":49},{"name":"MID","percent":49}],
                   "sectors":[{"name":"Technology","percent":100}]},
                  {"symbol":"ODD","isKnown":false,"sizes":[],"sectors":[]},
                  {"symbol":"OTHER","isKnown":true,"sizes":[{"name":"LARGE","percent":100}],"sectors":[{"name":"Energy","percent":100}]}]}"""));

        List<EtfSplitRow> rows = service.requestSplits(SectorMarket.US,
                List.of(new EtfName("NEW", "New Light ETF"), new EtfName("new", null), new EtfName("ODD", "")), AiProviderChoice.AUTO).rows();

        assertEquals(1, rows.size());
        assertEquals(EtfSplitSource.SPLIT, rows.getFirst().source());
        assertEquals(List.of(new Weight("LARGE", 50.0), new Weight("MID", 50.0)), rows.getFirst().sizes());
        ArgumentCaptor<SectorAnalysisPrompt> prompt = ArgumentCaptor.forClass(SectorAnalysisPrompt.class);
        verify(gemini).fetchAnalysis(prompt.capture());
        assertTrue(prompt.getValue().request().endsWith("The ETFs:\nNEW: New Light ETF\nODD"));
        assertEquals(List.of("NEW"), table.stream().map(EtfSplit::getSymbol).toList());

        // A new estimate replaces the row.
        service.requestSplits(SectorMarket.US, List.of(new EtfName("NEW", null)), AiProviderChoice.GEMINI);
        assertEquals(1, table.size());
    }

    @Test
    void anUnusableAnswerSavesNothing() {
        when(gemini.fetchAnalysis(any())).thenReturn(new SectorAnalysisAnswer("model", "no json"));
        ResearchRejectedException refusal = assertThrows(ResearchRejectedException.class,
                () -> service.requestSplits(SectorMarket.US, List.of(new EtfName("NEW", null)), AiProviderChoice.GEMINI));
        assertEquals("Gemini: The AI answer was not a list of ETFs.", refusal.getMessage());
        assertTrue(table.isEmpty());
    }
}
