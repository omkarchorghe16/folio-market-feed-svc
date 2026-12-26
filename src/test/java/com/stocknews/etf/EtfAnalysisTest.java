package com.stocknews.etf;

import com.stocknews.ai.AiApiCallRepository;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderChoice;
import com.stocknews.ai.AnalysisNewsItem;
import com.stocknews.ai.news.AnalysisNewsClient;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.ResearchProperties;
import com.stocknews.ai.ResearchTaskRunner;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPart;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.stocknews.common.exception.ResearchRejectedException;
import com.stocknews.common.model.SectorMarket;
import com.stocknews.prompt.PromptFiles;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EtfAnalysisTest {
    private static final String ANSWER = """
            {"summary":"SPY tracks the S&P 500.","objective":"Holds the 500 stocks.",
             "keyFacts":[{"label":"Expense ratio","value":"0.09%","note":"as of 2025"},{"label":"","value":"x","note":""}],
             "fundamentals":{"asOf":"Dec 2026","assessment":"Fairly valued.","groups":[
               {"name":"Valuation","rating":"average","metrics":[{"label":"P/E","value":"22","note":"5y avg 19"},{"label":"","value":"","note":""}]},
               {"name":"Quality","rating":"?","metrics":[]}]},
             "alternatives":[{"name":"Small Fund","symbol":"SMF","scale":"small","aum":"$200M","comparison":"cheaper"},
                             {"name":"Odd Fund","symbol":"ODD","scale":"huge","aum":"","comparison":""},{"name":"","symbol":"","scale":"MID","aum":"","comparison":""}],
             "holdings":[{"name":"Apple","symbol":"AAPL","weightPercent":7.1},{"name":"","symbol":"","weightPercent":1}],
             "sectors":[{"name":"Technology","percent":31},{"name":" ","percent":2}],
             "risks":[{"title":"Concentration","level":"extreme","detail":""},{"title":"","level":"LOW","detail":""}],
             "performance":{"asOf":"2025","returns":[{"period":"1y","percent":null},{"period":"","percent":3}],"risk":[],"notes":""},
             "verdict":{"attractiveness":"high","riskLevel":"nonsense","cost":"low","opportunity":"MEDIUM",
                        "researchFurther":["Fees"],"avoid":[" "],"reasoning":"ok"}}""";

    private final ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().build();
    private final EtfAnalysisParser parser = new EtfAnalysisParser(objectMapper);
    private final EtfAnalysisRepository repository = mock(EtfAnalysisRepository.class);
    private final AiApiCallRepository callRepository = mock(AiApiCallRepository.class);
    private final ResearchTaskRunner runner = mock(ResearchTaskRunner.class);
    private final List<EtfAnalysis> saved = new ArrayList<>();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC);
    private FakeClient gemini;
    private FakeClient groq;

    private static final class FakeClient implements SectorAnalysisClient {
        private final AiProvider provider;
        private final boolean configured;
        private Function<SectorAnalysisPrompt, SectorAnalysisAnswer> behaviour;
        private final List<SectorAnalysisPrompt> prompts = new ArrayList<>();

        FakeClient(AiProvider provider, boolean configured) {
            this.provider = provider;
            this.configured = configured;
            this.behaviour = prompt -> new SectorAnalysisAnswer(provider + "-model", ANSWER);
        }

        @Override public AiProvider provider() { return provider; }
        @Override public boolean isConfigured() { return configured; }
        @Override public List<SectorAnalysisPart> parts() { return List.of(SectorAnalysisPart.CORE); }

        @Override
        public SectorAnalysisAnswer fetchAnalysis(SectorAnalysisPrompt prompt) {
            prompts.add(prompt);
            return behaviour.apply(prompt);
        }
    }

    @BeforeEach
    void setUp() {
        doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(0)).run();
            return null;
        }).when(runner).run(any(Runnable.class));
        when(repository.save(any(EtfAnalysis.class))).thenAnswer(invocation -> {
            EtfAnalysis analysis = invocation.getArgument(0);
            saved.removeIf(old -> old.getProvider() == analysis.getProvider());
            saved.add(analysis);
            return analysis;
        });
        when(repository.findByMarketAndSymbol(any(), any())).thenAnswer(invocation -> saved.stream()
                .filter(analysis -> analysis.getMarket() == invocation.getArgument(0)
                        && analysis.getSymbol().equals(invocation.getArgument(1)))
                .toList());
        when(repository.findByMarketAndSymbolAndProvider(any(), any(), any())).thenAnswer(invocation -> saved.stream()
                .filter(analysis -> analysis.getMarket() == invocation.getArgument(0)
                        && analysis.getSymbol().equals(invocation.getArgument(1))
                        && analysis.getProvider() == invocation.getArgument(2))
                .findFirst());
        gemini = new FakeClient(AiProvider.GEMINI, true);
        groq = new FakeClient(AiProvider.GROQ, true);
    }

    private final AnalysisNewsClient newsClient = org.mockito.Mockito.mock(AnalysisNewsClient.class);

    private EtfAnalysisService service(SectorAnalysisClient... clients) {
        ResearchProperties properties = new ResearchProperties();
        return new EtfAnalysisService(repository, callRepository,
                new EtfAnalysisPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), properties)::read), parser, runner,
                properties, objectMapper, List.of(clients), newsClient, clock, org.mockito.Mockito.mock(com.stocknews.ai.RawAnswers.class));
    }

    private static EtfAnalysisRequest spy() {
        return new EtfAnalysisRequest(" spy ", "SPDR S&P 500 ETF Trust", List.of("S&P 500"));
    }

    @Test
    void parserKeepsUsableEntriesAndFixesUnknownLevels() {
        EtfAnalysisContent content = parser.parse(ANSWER);

        assertEquals(2, content.keyFacts().size());
        assertEquals(2, content.holdings().size());
        assertEquals(2, content.sectors().size());
        assertEquals("MEDIUM", content.risks().get(0).level());
        assertEquals(2, content.risks().size());
        assertEquals(2, content.performance().returns().size());
        assertNull(content.performance().returns().get(0).percent());
        assertEquals("HIGH", content.verdict().attractiveness());
        assertEquals("MEDIUM", content.verdict().riskLevel());
        assertEquals("LOW", content.verdict().cost());
        assertEquals(List.of(), content.verdict().avoid());
        assertEquals(3, content.alternatives().size());
        assertEquals("SMALL", content.alternatives().get(0).scale());
        assertEquals("", content.alternatives().get(1).scale());
    }

    @Test
    void parserKeepsFundamentalGroupsWithFiguresAndDropsEmptyOnes() {
        EtfAnalysisContent.Fundamentals fundamentals = parser.parse(ANSWER).fundamentals();

        assertEquals("Fairly valued.", fundamentals.assessment());
        assertEquals(1, fundamentals.groups().size());
        assertEquals("AVERAGE", fundamentals.groups().get(0).rating());
        assertEquals(1, fundamentals.groups().get(0).metrics().size());
        assertNull(parser.parse("{\"summary\":\"Old\"}").fundamentals());
    }

    @Test
    void theRulesAskForFundamentalsAndAlternativesOfEverySize() {
        EtfAnalysisPromptFactory factory = new EtfAnalysisPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), new ResearchProperties())::read);
        SectorAnalysisPrompt prompt = factory.createPrompt(SectorMarket.US, "SPY", "SPDR S&P 500", List.of(), false);

        assertTrue(prompt.rules().contains("fundamentals:"));
        assertTrue(prompt.rules().contains("For a SMALL ETF give mostly SMALL and MID alternatives"));
        assertTrue(prompt.rules().contains("at most 2 LARGE and the rest MID and SMALL"));
        assertTrue(prompt.schema().at("/properties/alternatives/items/properties").has("aum"));
    }

    @Test
    void parserRejectsAnAnswerWithoutSummaryAndText() {
        assertThrows(AiProviderException.class, () -> parser.parse("{\"summary\":\" \"}"));
        assertThrows(AiProviderException.class, () -> parser.parse("not json"));
    }

    @Test
    void showsWhatIsWrittenSoFarBeforeTheAnswerIsSaved() {
        List<EtfAnalysesResponse> meanwhile = new ArrayList<>();
        EtfAnalysisService service = service(gemini, groq);
        gemini.behaviour = prompt -> {
            // Too little to read yet: the reader is shown nothing.
            prompt.onDraft().accept("{}");
            prompt.onDraft().accept("{\"summary\":\"Half written.\"}");
            meanwhile.add(service.getAnalyses(SectorMarket.US, "SPY"));
            return new SectorAnalysisAnswer("GEMINI-model", "{\"summary\":\"Whole.\"}");
        };

        service.requestAnalysis(SectorMarket.US, spy(), AiProviderChoice.GEMINI);

        assertEquals("Half written.", meanwhile.get(0).analyses().get(0).content().summary());
        assertEquals("still writing", meanwhile.get(0).analyses().get(0).model());
        assertEquals(List.of(AiProvider.GEMINI), meanwhile.get(0).pending());
        assertEquals("Whole.", service.getAnalyses(SectorMarket.US, "SPY").analyses().get(0).content().summary());
    }

    @Test
    void promptNamesTheEtfItsMarketAndTypesAsData() {
        EtfAnalysisPromptFactory factory = new EtfAnalysisPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), new ResearchProperties())::read);

        SectorAnalysisPrompt india = factory.createPrompt(SectorMarket.INDIA, "NIFTYBEES", "Nippon India Nifty 50 BeES",
                List.of("Nifty 50", "Index"), false);
        SectorAnalysisPrompt us = factory.createPrompt(SectorMarket.US, "GLD", "", List.of(), false);

        assertTrue(india.request().contains("Ticker: NIFTYBEES on NSE"));
        assertTrue(india.request().contains("Nifty 50, Index"));
        assertTrue(india.request().contains("Indian rupees"));
        assertTrue(india.request().contains("Nippon India Nifty 50 BeES (NIFTYBEES)"));
        assertFalse(india.ownerPrompt().contains("{{"));
        assertTrue(us.request().contains("Analyse the ETF GLD for an investor in the United States"));
        assertTrue(us.request().contains("none given"));
        assertTrue(us.schema().get("properties").has("holdings"));
        assertFalse(us.schema().get("properties").has("stocks"));
    }

    @Test
    void asksForTheStockTableOnlyWhenTheProviderHasRoomForIt() {
        EtfAnalysisPromptFactory factory = new EtfAnalysisPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), new ResearchProperties())::read);

        SectorAnalysisPrompt prompt = factory.createPrompt(SectorMarket.US, "SPY", "", List.of(), true);

        assertTrue(prompt.rules().contains("up to 10 LARGE, 10 MID and 10 SMALL"));
        assertTrue(prompt.schema().get("properties").has("stocks"));
        assertTrue(prompt.schema().get("required").toString().contains("\"stocks\""));
    }

    @Test
    void geminiWritesAndTheAnalysisIsSavedUnderTheUpperCaseTicker() {
        EtfAnalysesResponse response = service(gemini, groq).requestAnalysis(SectorMarket.US, spy(), AiProviderChoice.AUTO);

        assertEquals(List.of(AiProvider.GEMINI), response.pending());
        assertEquals(1, gemini.prompts.size());
        assertEquals(0, groq.prompts.size());
        assertEquals("SPY", saved.get(0).getSymbol());
        assertEquals(SectorMarket.US, saved.get(0).getMarket());
        EtfAnalysesResponse after = service(gemini, groq).getAnalyses(SectorMarket.US, "spy");
        assertEquals("SPY tracks the S&P 500.", after.analyses().get(0).content().summary());
        assertEquals("GEMINI-model", after.analyses().get(0).model());
        assertTrue(service(gemini, groq).getAnalyses(SectorMarket.INDIA, "SPY").analyses().isEmpty());
    }

    @Test
    void theSectionsTheModelWritesAreKeptAndAnAnalysisWithoutThemStillReads() {
        EtfAnalysisContent content = parser.parse("""
                {"summary":"S","sections":[{"title":" News ","text":"Flows rose.","bullets":[],"columns":[],"rows":[]},
                  {"title":"","text":"no title","bullets":[],"columns":[],"rows":[]}]}""");

        assertEquals(2, content.sections().size());
        assertEquals("News", content.sections().get(0).title());
        assertTrue(parser.parse("{\"summary\":\"S\"}").sections().isEmpty());
    }

    @Test
    void newsFoundByTheServerGoesToThePromptAndIsSavedWithTheAnalysis() {
        org.mockito.Mockito.when(newsClient.search(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(false))).thenReturn(List.of(
                new AnalysisNewsItem("2026-12-18", "Fund inflows hit record", "Reuters")));

        service(gemini, groq).requestAnalysis(SectorMarket.US, spy(), AiProviderChoice.AUTO);

        String request = gemini.prompts.get(0).request();
        assertTrue(request.contains("2026-12-18 | Fund inflows hit record | Reuters"));
        EtfAnalysisContent content = service(gemini, groq).getAnalyses(SectorMarket.US, "SPY").analyses().get(0).content();
        assertEquals("Reuters", content.news().get(0).publisher());
    }

    @Test
    void groqWritesWhenGeminiFails() {
        gemini.behaviour = prompt -> {
            throw new AiProviderException("Gemini is busy");
        };

        service(gemini, groq).requestAnalysis(SectorMarket.INDIA, new EtfAnalysisRequest("GOLDBEES", null, List.of()),
                AiProviderChoice.AUTO);

        assertEquals(AiProvider.GROQ, saved.get(0).getProvider());
        assertNull(saved.get(0).getEtfName());
    }

    @Test
    void aRateLimitPausesTheProviderAndTheReasonIsShown() {
        gemini.behaviour = prompt -> {
            throw AiProviderException.rateLimit("Gemini reached its free limit", null, null);
        };
        EtfAnalysisService service = service(gemini);

        service.requestAnalysis(SectorMarket.US, spy(), AiProviderChoice.GEMINI);

        assertEquals("Gemini reached its free limit", service.getAnalyses(SectorMarket.US, "SPY").failures().get(0).message());
        ResearchRejectedException refusal = assertThrows(ResearchRejectedException.class,
                () -> service.requestAnalysis(SectorMarket.US, spy(), AiProviderChoice.GEMINI));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, refusal.getStatus());
    }

    @Test
    void refusesWithoutAnApiKey() {
        EtfAnalysisService service = service(new FakeClient(AiProvider.GEMINI, false), new FakeClient(AiProvider.GROQ, false));

        ResearchRejectedException refusal = assertThrows(ResearchRejectedException.class,
                () -> service.requestAnalysis(SectorMarket.US, spy(), AiProviderChoice.AUTO));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, refusal.getStatus());
        assertTrue(saved.isEmpty());
    }
}
