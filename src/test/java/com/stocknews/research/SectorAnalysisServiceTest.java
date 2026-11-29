package com.stocknews.research;

import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.ResearchSectorRequest;
import com.stocknews.dto.SectorAnalysesResponse;
import com.stocknews.exception.DuplicateResourceException;
import com.stocknews.exception.ResearchRejectedException;
import com.stocknews.model.AiProvider;
import com.stocknews.model.SectorMarket;
import com.stocknews.repository.AiApiCallRepository;
import com.stocknews.repository.IndiaSectorAnalysisRepository;
import com.stocknews.repository.UsSectorAnalysisRepository;
import com.stocknews.service.ResearchSectorService;
import com.stocknews.service.SectorAnalysisService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Runs on H2 with fake providers; background work waits until the test runs it. */
@SpringBootTest(properties = {"research.cooldown-seconds=0", "research.daily-call-limit=1000"})
class SectorAnalysisServiceTest {

    @Autowired
    private SectorAnalysisService sectorAnalysisService;
    @Autowired
    private ResearchSectorService researchSectorService;
    @Autowired
    private UsSectorAnalysisRepository usSectorAnalysisRepository;
    @Autowired
    private IndiaSectorAnalysisRepository indiaSectorAnalysisRepository;
    @Autowired
    private AiApiCallRepository aiApiCallRepository;

    @MockitoBean
    private ResearchTaskRunner researchTaskRunner;
    @MockitoBean(name = "geminiSectorAnalysisClient")
    private com.stocknews.ai.gemini.GeminiSectorAnalysisClient geminiClient;
    @MockitoBean(name = "groqSectorAnalysisClient")
    private com.stocknews.ai.groq.GroqSectorAnalysisClient groqClient;

    private final List<Runnable> tasks = new ArrayList<>();
    private Integer sectorId;

    @BeforeEach
    void setUp() {
        usSectorAnalysisRepository.deleteAll();
        aiApiCallRepository.deleteAll();
        doAnswer(invocation -> tasks.add(invocation.getArgument(0))).when(researchTaskRunner).run(any());
        sectorId = researchSectorService.createSector(new ResearchSectorRequest(SectorMarket.US,
                "Test " + UUID.randomUUID().toString().substring(0, 8), null)).id();
    }

    private static void answer(SectorAnalysisClient client, AiProvider provider, String summary) {
        when(client.provider()).thenReturn(provider);
        when(client.isConfigured()).thenReturn(true);
        when(client.fetchAnalysis(any(SectorAnalysisPrompt.class)))
                .thenReturn(new SectorAnalysisAnswer("test-model", "{\"summary\":\"" + summary + "\"}"));
    }

    private void runTasks() {
        tasks.forEach(Runnable::run);
        tasks.clear();
    }

    private SectorAnalysesResponse request(AiProviderChoice choice) {
        return sectorAnalysisService.requestAnalysis(sectorId, SectorMarket.US, choice);
    }

    private SectorAnalysesResponse read() {
        return sectorAnalysisService.getAnalyses(sectorId, SectorMarket.US);
    }

    @Test
    void startsWithTheStarterListsOfBothMarkets() {
        assertTrue(researchSectorService.listSectors(SectorMarket.US).stream()
                .anyMatch(sector -> sector.name().equals("Quantum Computing") && sector.builtIn()));
        assertTrue(researchSectorService.listSectors(SectorMarket.INDIA).stream()
                .anyMatch(sector -> sector.name().equals("Railways")));
    }

    @Test
    void refusesASectorNameThatExistsInTheMarket() {
        ResearchSectorRequest duplicate = new ResearchSectorRequest(SectorMarket.US, "banking", null);

        assertThrows(DuplicateResourceException.class, () -> researchSectorService.createSector(duplicate));
    }

    @Test
    void autoUsesGeminiAndSavesOnlyItsAnalysis() {
        answer(geminiClient, AiProvider.GEMINI, "From Gemini");
        answer(groqClient, AiProvider.GROQ, "From Groq");

        assertEquals(List.of(AiProvider.GEMINI), request(AiProviderChoice.AUTO).pending());
        runTasks();

        SectorAnalysesResponse saved = read();
        assertTrue(saved.pending().isEmpty());
        assertEquals("From Gemini", saved.analyses().get(0).content().summary());
        assertEquals(1, saved.analyses().size());
        verify(groqClient, never()).fetchAnalysis(any());
        assertTrue(indiaSectorAnalysisRepository.findBySectorId(sectorId).isEmpty());
    }

    @Test
    void autoFallsBackToGroqAndReportsWhyGeminiGaveNothing() {
        answer(geminiClient, AiProvider.GEMINI, "unused");
        answer(groqClient, AiProvider.GROQ, "From Groq");
        when(geminiClient.fetchAnalysis(any())).thenThrow(new AiProviderException("Gemini request failed"));

        request(AiProviderChoice.AUTO);
        runTasks();

        SectorAnalysesResponse saved = read();
        assertEquals(AiProvider.GROQ, saved.analyses().get(0).provider());
        assertEquals("Gemini request failed", saved.failures().get(0).message());
        assertTrue(saved.pending().isEmpty());
    }

    @Test
    void aNewFetchReplacesOnlyThatProvidersAnalysisAndAFailureKeepsIt() {
        answer(geminiClient, AiProvider.GEMINI, "First");
        answer(groqClient, AiProvider.GROQ, "Groq view");
        request(AiProviderChoice.GEMINI);
        request(AiProviderChoice.GROQ);
        runTasks();
        answer(geminiClient, AiProvider.GEMINI, "Second");
        request(AiProviderChoice.GEMINI);
        runTasks();
        when(geminiClient.fetchAnalysis(any())).thenReturn(new SectorAnalysisAnswer("test-model", "broken"));
        request(AiProviderChoice.GEMINI);
        runTasks();

        SectorAnalysesResponse saved = read();
        assertEquals(List.of("Second", "Groq view"),
                saved.analyses().stream().map(analysis -> analysis.content().summary()).toList());
        assertEquals(AiProvider.GEMINI, saved.failures().get(0).provider());
    }

    @Test
    void aRequestAlreadyRunningStartsNoSecondCall() {
        answer(geminiClient, AiProvider.GEMINI, "Once");
        request(AiProviderChoice.GEMINI);
        request(AiProviderChoice.GEMINI);

        assertEquals(1, tasks.size());
        runTasks();
    }

    @Test
    void refusesAProviderWithoutAKey() {
        when(geminiClient.provider()).thenReturn(AiProvider.GEMINI);
        when(geminiClient.isConfigured()).thenReturn(false);

        ResearchRejectedException exception =
                assertThrows(ResearchRejectedException.class, () -> request(AiProviderChoice.GEMINI));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
    }
}
