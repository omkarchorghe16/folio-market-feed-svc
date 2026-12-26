package com.stocknews.research;

import com.stocknews.ai.AiApiCallRepository;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderChoice;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.ResearchTaskRunner;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPart;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.stocknews.common.exception.DuplicateResourceException;
import com.stocknews.common.exception.ResearchRejectedException;
import com.stocknews.common.model.SectorMarket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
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

    /** These tests add sectors and industries to analyse them; the real check asks an AI provider. */
    @MockitoBean
    private ResearchNameChecker researchNameChecker;
    @Autowired
    private SectorAnalysisService sectorAnalysisService;
    @Autowired
    private ResearchSectorService researchSectorService;
    @Autowired
    private ResearchIndustryService researchIndustryService;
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
        when(client.parts()).thenReturn(List.of(SectorAnalysisPart.CORE));
        when(client.fetchAnalysis(any(SectorAnalysisPrompt.class)))
                .thenReturn(new SectorAnalysisAnswer("test-model", "{\"summary\":\"" + summary + "\"}"));
    }

    private static final String STOCKS =
            "{\"stocks\":[{\"name\":\"Big Co\",\"symbol\":\"BIG\",\"capSize\":\"large\",\"weightPercent\":12.5},"
                    + "{\"name\":\"\",\"symbol\":\"\"},{\"name\":\"Odd Co\",\"capSize\":\"HUGE\",\"weightPercent\":140}]}";

    private static final String SECTIONS =
            "{\"sections\":[{\"title\":\"Raw materials\",\"text\":\"Silicon wafers.\",\"bullets\":[],"
                    + "\"columns\":[\"Material\",\"Share\"],\"rows\":[{\"cells\":[\"Silicon\",\"40%\"]}]},"
                    + "{\"title\":\"\",\"text\":\"dropped\",\"bullets\":[],\"columns\":[],\"rows\":[]}]}";

    /** Gemini writes all five parts, answering them in order. */
    private void answerParts(String summary, String competition, String outlook) {
        answer(geminiClient, AiProvider.GEMINI, summary);
        when(geminiClient.parts()).thenReturn(List.of(SectorAnalysisPart.values()));
        when(geminiClient.fetchAnalysis(any(SectorAnalysisPrompt.class))).thenReturn(
                new SectorAnalysisAnswer("test-model", "{\"summary\":\"" + summary + "\"}"),
                new SectorAnalysisAnswer("test-model", competition),
                new SectorAnalysisAnswer("test-model", outlook),
                new SectorAnalysisAnswer("test-model", STOCKS),
                new SectorAnalysisAnswer("test-model", SECTIONS));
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
        assertEquals(saved.analyses().get(0).generatedAt().truncatedTo(ChronoUnit.MILLIS),
                researchSectorService.listSectors(SectorMarket.US).stream()
                        .filter(sector -> sector.id().equals(sectorId)).findFirst().orElseThrow()
                        .lastGeneratedAt().truncatedTo(ChronoUnit.MILLIS));
        assertTrue(saved.analyses().get(0).tickerChecks().isEmpty());
        assertTrue(indiaSectorAnalysisRepository.findBySectorId(sectorId).isEmpty());
    }

    @Test
    void autoFallsBackToGroqAndSaysNothingOfGeminiOnceThereIsAnAnalysis() {
        answer(geminiClient, AiProvider.GEMINI, "unused");
        answer(groqClient, AiProvider.GROQ, "From Groq");
        when(geminiClient.fetchAnalysis(any())).thenThrow(new AiProviderException("Gemini request failed"));

        request(AiProviderChoice.AUTO);
        runTasks();

        SectorAnalysesResponse saved = read();
        assertEquals(AiProvider.GROQ, saved.analyses().get(0).provider());
        assertTrue(saved.failures().isEmpty());
        assertTrue(saved.pending().isEmpty());
    }

    @Test
    void aNewFetchReplacesTheOneAnalysisWhicheverProviderWroteItAndAFailureKeepsIt() {
        answer(geminiClient, AiProvider.GEMINI, "First");
        answer(groqClient, AiProvider.GROQ, "Groq view");
        request(AiProviderChoice.GEMINI);
        runTasks();
        request(AiProviderChoice.GROQ);
        runTasks();
        assertEquals(List.of("Groq view"), read().analyses().stream().map(analysis -> analysis.content().summary()).toList());
        answer(geminiClient, AiProvider.GEMINI, "Second");
        request(AiProviderChoice.GEMINI);
        runTasks();
        when(geminiClient.fetchAnalysis(any())).thenReturn(new SectorAnalysisAnswer("test-model", "broken"));
        request(AiProviderChoice.GEMINI);
        runTasks();

        SectorAnalysesResponse saved = read();
        assertEquals(List.of("Second"), saved.analyses().stream().map(analysis -> analysis.content().summary()).toList());
        assertEquals(AiProvider.GEMINI, saved.failures().get(0).provider());
    }

    @Test
    void savesAllPartsAsOneAnalysis() {
        answerParts("Whole", "{\"fiveForces\":[{\"force\":\"RIVALRY\",\"rating\":\"HIGH\"}]}",
                "{\"riskMap\":[{\"risk\":\"Rates\",\"level\":\"LOW\"}]}");

        request(AiProviderChoice.GEMINI);
        runTasks();

        SectorAnalysisContent content = read().analyses().get(0).content();
        assertEquals("RIVALRY", content.competition().fiveForces().get(0).force());
        assertEquals("Rates", content.outlook().riskMap().get(0).risk());
        // Rows without a company are dropped; an unknown size and an impossible weight are left empty.
        assertEquals(2, content.stocks().size());
        assertEquals("LARGE", content.stocks().get(0).capSize());
        assertEquals(12.5, content.stocks().get(0).weightPercent());
        assertEquals("", content.stocks().get(1).capSize());
        assertNull(content.stocks().get(1).weightPercent());
        // The parts the prompt asked for are kept without the one that has no title.
        assertEquals(2, content.sections().size());
        assertEquals("Raw materials", content.sections().get(0).title());
        assertEquals("40%", content.sections().get(0).rows().get(0).cells().get(1));
        assertEquals(5, aiApiCallRepository.count());
    }

    @Test
    void savesWhatWasWrittenWhenNothingBetterIsSaved() {
        answerParts("Partial", "broken", "{\"riskMap\":[{\"risk\":\"Rates\",\"level\":\"LOW\"}]}");
        answer(groqClient, AiProvider.GROQ, "unused");

        request(AiProviderChoice.AUTO);
        runTasks();

        SectorAnalysesResponse saved = read();
        assertEquals(null, saved.analyses().get(0).content().competition());
        assertTrue(saved.failures().get(0).message().startsWith("Saved without some sections"));
        assertTrue(saved.pending().isEmpty());
        verify(groqClient, never()).fetchAnalysis(any());
    }

    @Test
    void keepsACompleteAnalysisWhenALaterOneHasGaps() {
        String competition = "{\"fiveForces\":[{\"force\":\"RIVALRY\",\"rating\":\"HIGH\"}]}";
        String outlook = "{\"riskMap\":[{\"risk\":\"Rates\",\"level\":\"LOW\"}]}";
        answerParts("Complete", competition, outlook);
        request(AiProviderChoice.GEMINI);
        runTasks();
        answerParts("Newer", "broken", outlook);

        request(AiProviderChoice.GEMINI);
        runTasks();

        SectorAnalysesResponse saved = read();
        assertEquals("Complete", saved.analyses().get(0).content().summary());
        assertTrue(saved.failures().get(0).message().endsWith("The saved analysis is unchanged"));
    }

    @Test
    void savesAnIndustryAnalysisApartFromTheSectorsAndAsksForNoOutlook() {
        Integer industryId = researchIndustryService.createIndustry(sectorId,
                new ResearchIndustryRequest(SectorMarket.US, "Foundries", null)).id();
        answerParts("Industry view", "{\"fiveForces\":[{\"force\":\"RIVALRY\",\"rating\":\"HIGH\"}]}", "unused");
        when(geminiClient.fetchAnalysis(any(SectorAnalysisPrompt.class))).thenReturn(
                new SectorAnalysisAnswer("test-model",
                        "{\"summary\":\"Industry view\",\"industries\":[{\"name\":\"Sibling\"}]}"),
                new SectorAnalysisAnswer("test-model",
                        "{\"fiveForces\":[{\"force\":\"RIVALRY\",\"rating\":\"HIGH\"}]}"),
                new SectorAnalysisAnswer("test-model", STOCKS),
                new SectorAnalysisAnswer("test-model", SECTIONS));

        sectorAnalysisService.requestIndustryAnalysis(sectorId, industryId, SectorMarket.US, AiProviderChoice.GEMINI);
        runTasks();

        SectorAnalysesResponse saved =
                sectorAnalysisService.getIndustryAnalyses(sectorId, industryId, SectorMarket.US);
        assertEquals("Foundries", saved.industryName());
        assertEquals("Industry view", saved.analyses().get(0).content().summary());
        assertTrue(saved.analyses().get(0).content().industries().isEmpty());
        assertTrue(saved.failures().isEmpty());
        assertEquals(4, aiApiCallRepository.count());
        assertTrue(read().analyses().isEmpty());
        assertEquals(List.of(AiProvider.GEMINI), researchIndustryService
                .listIndustries(sectorId, SectorMarket.US).get(0).savedProviders());
    }

    @Test
    void startsWithTheIndustriesOfTheBuiltInSectors() {
        Integer semiconductors = researchSectorService.listSectors(SectorMarket.INDIA).stream()
                .filter(sector -> sector.name().equals("Semiconductors")).findFirst().orElseThrow().id();

        assertTrue(researchIndustryService.listIndustries(semiconductors, SectorMarket.INDIA).stream()
                .anyMatch(industry -> industry.name().equals("Foundries") && industry.builtIn()));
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
