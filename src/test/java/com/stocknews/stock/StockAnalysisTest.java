package com.stocknews.stock;

import com.stocknews.ai.AiApiCallRepository;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderChoice;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.AnalysisNewsItem;
import com.stocknews.ai.news.AnalysisNewsClient;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The stock analysis service, prompt and parser, with fake providers. */
class StockAnalysisTest {
    private static final String ANSWER = """
            {"summary":"Apple sells iPhones and services.","business":"Phones, Macs and services.",
             "keyFacts":[{"label":"P/E","value":"30","note":"FY2025"},{"label":"","value":"x","note":""}],
             "fundamentals":{"asOf":"FY2025","assessment":"Profitable and cash rich.","groups":[
               {"name":"Profitability","rating":"strong","metrics":[{"label":"ROE","value":"150%","note":"vs peers 20%"},{"label":"","value":"x","note":""}]},
               {"name":"Valuation","rating":"cheap-ish","metrics":[{"label":"P/E","value":"30","note":"5y avg 25"}]},
               {"name":"Empty group","rating":"WEAK","metrics":[]}]},
             "segments":[{"name":"iPhone","percent":51},{"name":" ","percent":2}],
             "strengths":["Brand"," "],"weaknesses":[],
             "risks":[{"title":"China","level":"extreme","detail":""},{"title":"","level":"LOW","detail":""}],
             "peers":[{"name":"Samsung","symbol":"005930","scale":"large","marketCap":"$300B","comparison":""},
                      {"name":"Small Co","symbol":"SMC","scale":"tiny","marketCap":"$1B","niche":"budget phones","peRatio":"14.2","comparison":""},
                      {"name":"","symbol":"X","scale":"MID","marketCap":"","comparison":""}],
             "performance":{"asOf":"2025","returns":[{"period":"1y","percent":null},{"period":"","percent":3}],"risk":[],"notes":""},
             "verdict":{"attractiveness":"high","riskLevel":"nonsense","valuation":"expensive","opportunity":"MEDIUM",
                        "researchFurther":["Margins"],"watch":[" "],"reasoning":"ok"}}""";

    private final ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().build();
    private final StockAnalysisParser parser = new StockAnalysisParser(objectMapper);
    private final StockAnalysisRepository repository = mock(StockAnalysisRepository.class);
    private final AiApiCallRepository callRepository = mock(AiApiCallRepository.class);
    private final ResearchTaskRunner runner = mock(ResearchTaskRunner.class);
    private final List<StockAnalysis> saved = new ArrayList<>();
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
        when(repository.save(any(StockAnalysis.class))).thenAnswer(invocation -> {
            StockAnalysis analysis = invocation.getArgument(0);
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

    private final AnalysisNewsClient newsClient = mock(AnalysisNewsClient.class);

    private StockAnalysisService service(SectorAnalysisClient... clients) {
        ResearchProperties properties = new ResearchProperties();
        return new StockAnalysisService(repository, callRepository,
                new StockAnalysisPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), properties)::read), parser, runner,
                properties, objectMapper, List.of(clients), newsClient, clock, org.mockito.Mockito.mock(com.stocknews.ai.RawAnswers.class));
    }

    private static StockAnalysisRequest apple() {
        return new StockAnalysisRequest(" aapl ", " Apple Inc. ", "Technology", "Consumer Electronics", "Consumer Tech");
    }

    @Test
    void parserKeepsUsableEntriesAndFixesUnknownLevels() {
        StockAnalysisContent content = parser.parse(ANSWER);

        assertEquals(2, content.keyFacts().size());
        assertEquals(2, content.segments().size());
        assertEquals(List.of("Brand"), content.strengths());
        assertEquals("MEDIUM", content.risks().get(0).level());
        assertEquals(2, content.risks().size());
        assertEquals(3, content.peers().size());
        assertEquals("LARGE", content.peers().get(0).scale());
        assertEquals("", content.peers().get(1).scale());
        assertEquals(2, content.performance().returns().size());
        assertNull(content.performance().returns().get(0).percent());
        assertEquals("HIGH", content.verdict().attractiveness());
        assertEquals("MEDIUM", content.verdict().riskLevel());
        assertEquals("EXPENSIVE", content.verdict().valuation());
        assertEquals(List.of(), content.verdict().watch());
        assertEquals(List.of(), content.drivers());
    }

    @Test
    void parserKeepsFundamentalGroupsWithFiguresAndDropsEmptyOnes() {
        StockAnalysisContent.Fundamentals fundamentals = parser.parse(ANSWER).fundamentals();

        assertEquals("FY2025", fundamentals.asOf());
        assertEquals("Profitable and cash rich.", fundamentals.assessment());
        assertEquals(3, fundamentals.groups().size());
        assertEquals("STRONG", fundamentals.groups().get(0).rating());
        assertEquals(2, fundamentals.groups().get(0).metrics().size());
        assertEquals("", fundamentals.groups().get(1).rating());
    }

    @Test
    void anAnalysisSavedBeforeFundamentalsExistedStillReads() {
        StockAnalysisContent old = parser.parse("{\"summary\":\"Old\",\"peers\":[{\"name\":\"A\",\"symbol\":\"A\",\"comparison\":\"c\"}]}");

        assertNull(old.fundamentals());
        assertEquals("", old.peers().get(0).scale());
        assertNull(old.peers().get(0).peRatio());
    }

    @Test
    void theRulesAskForFundamentalsAndPeersOfEverySize() {
        StockAnalysisPromptFactory factory = new StockAnalysisPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), new ResearchProperties())::read);
        SectorAnalysisPrompt prompt = factory.createPrompt(SectorMarket.US, new StockAnalysisRequest("AAPL", "Apple", "", "", ""));

        assertTrue(prompt.rules().contains("fundamentals:"));
        assertTrue(prompt.rules().contains("Balance sheet"));
        assertTrue(prompt.rules().contains("For a SMALL company give mostly SMALL and MID peers"));
        assertTrue(prompt.rules().contains("for a LARGE company at most 2 LARGE peers"));
        assertTrue(prompt.schema().get("properties").has("fundamentals"));
        assertTrue(prompt.schema().at("/properties/peers/items/properties").has("scale"));
        assertTrue(prompt.schema().at("/required").toString().contains("fundamentals"));
    }

    @Test
    void peersShareTheNicheAndCarryTheirPriceToEarnings() {
        SectorAnalysisPrompt prompt = new StockAnalysisPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), new ResearchProperties())::read)
                .createPrompt(SectorMarket.US, apple());

        assertTrue(prompt.rules().contains("Never a generic peer"));
        assertTrue(prompt.schema().at("/properties/peers/items/required").toString().contains("\"niche\",\"peRatio\""));
        assertTrue(prompt.ownerPrompt().contains("SAME NICHE ONLY"));
        assertTrue(prompt.ownerPrompt().contains("12A. THE OPPOSITE SIDE"));
        StockAnalysisContent.Peer peer = parser.parse(ANSWER).peers().get(1);
        assertEquals("budget phones", peer.niche());
        assertEquals("14.2", peer.peRatio());
    }

    @Test
    void parserRejectsAnAnswerWithoutSummaryAndText() {
        assertThrows(AiProviderException.class, () -> parser.parse("{\"summary\":\" \"}"));
        assertThrows(AiProviderException.class, () -> parser.parse("not json"));
    }

    @Test
    void promptNamesTheStockItsCountryAndProfileAsData() {
        StockAnalysisPromptFactory factory = new StockAnalysisPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), new ResearchProperties())::read);

        SectorAnalysisPrompt india = factory.createPrompt(SectorMarket.INDIA,
                new StockAnalysisRequest("RELIANCE", "Reliance Industries Ltd.", "Energy", "Oil & Gas Refining", "Energy, Oil & Gas"));
        SectorAnalysisPrompt us = factory.createPrompt(SectorMarket.US, new StockAnalysisRequest("NVDA", "", "", "", ""));

        assertTrue(india.request().contains("Ticker: RELIANCE on NSE"));
        assertTrue(india.request().contains("Country: India"));
        assertTrue(india.request().contains("Industry: Oil & Gas Refining"));
        assertTrue(india.request().contains("Indian rupees"));
        assertTrue(india.ownerPrompt().contains("Reliance Industries Ltd. (RELIANCE)"));
        assertTrue(us.request().contains("Analyse the stock of NVDA for an investor in the United States"));
        assertTrue(us.request().contains("Country: United States"));
        assertTrue(!us.request().contains("Sector:"));
        assertTrue(india.request().contains("In the investor's watchlists: Energy, Oil & Gas"));
        assertTrue(!us.request().contains("watchlists"));
        assertTrue(us.schema().get("properties").has("peers"));
    }

    @Test
    void geminiWritesAndTheAnalysisIsSavedUnderTheUpperCaseTicker() {
        StockAnalysesResponse response = service(gemini, groq).requestAnalysis(SectorMarket.US, apple(), AiProviderChoice.AUTO);

        assertEquals(List.of(AiProvider.GEMINI), response.pending());
        assertEquals(1, gemini.prompts.size());
        assertEquals(0, groq.prompts.size());
        assertEquals("AAPL", saved.get(0).getSymbol());
        assertEquals("Apple Inc.", saved.get(0).getCompanyName());
        assertEquals(SectorMarket.US, saved.get(0).getMarket());
        StockAnalysesResponse after = service(gemini, groq).getAnalyses(SectorMarket.US, "aapl");
        assertEquals("Apple sells iPhones and services.", after.analyses().get(0).content().summary());
        assertEquals("GEMINI-model", after.analyses().get(0).model());
        assertTrue(service(gemini, groq).getAnalyses(SectorMarket.INDIA, "AAPL").analyses().isEmpty());
    }

    @Test
    void theSectionsTheModelWritesAreKeptAndCleaned() {
        StockAnalysisContent content = parser.parse("""
                {"summary":"S","sections":[
                  {"title":" Raw materials ","text":"Steel and coal.","bullets":["Steel 40%"," "],
                   "columns":["Material","Share"],"rows":[{"cells":["Steel"," 40% "]},{"cells":[" "," "]}]},
                  {"title":"","text":"no title","bullets":[],"columns":[],"rows":[]},
                  {"title":"Empty","text":" ","bullets":[],"columns":[],"rows":[]}]}""");

        assertEquals(2, content.sections().size());
        assertEquals("Raw materials", content.sections().get(0).title());
        assertEquals(List.of("Steel 40%"), content.sections().get(0).bullets());
        assertEquals(List.of("Steel", "40%"), content.sections().get(0).rows().get(0).cells());
        assertEquals(1, content.sections().get(0).rows().size());
    }

    @Test
    void anAnalysisSavedBeforeSectionsExistedStillReads() {
        StockAnalysisContent content = parser.parse("{\"summary\":\"S\"}");

        assertTrue(content.sections().isEmpty());
        assertTrue(content.news().isEmpty());
    }

    @Test
    void newsFoundByTheServerGoesToThePromptAndIsSavedWithTheAnalysis() {
        when(newsClient.search(any(), any(), org.mockito.ArgumentMatchers.eq(false))).thenReturn(List.of(
                new AnalysisNewsItem("2026-12-18", "Apple unveils chip", "Reuters")));

        service(gemini, groq).requestAnalysis(SectorMarket.US, apple(), AiProviderChoice.AUTO);

        String request = gemini.prompts.get(0).request();
        assertTrue(request.contains("2026-12-18 | Apple unveils chip | Reuters"));
        StockAnalysisContent content = service(gemini, groq).getAnalyses(SectorMarket.US, "AAPL").analyses().get(0).content();
        assertEquals("Reuters", content.news().get(0).publisher());
    }

    @Test
    void withoutNewsThePromptAsksForNoOldNews() {
        service(gemini, groq).requestAnalysis(SectorMarket.US, apple(), AiProviderChoice.AUTO);

        String request = gemini.prompts.get(0).request();
        assertTrue(request.contains("give no older news"));
        assertTrue(!request.contains("MODEL KNOWLEDGE"));
    }

    @Test
    void theClientsThePartnersAndTheBusinessCycleAreAlwaysAskedFor() {
        SectorAnalysisPrompt prompt = new StockAnalysisPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), new ResearchProperties())::read)
                .createPrompt(SectorMarket.INDIA, apple());

        assertTrue(prompt.rules().contains("\"Clients and revenue\""));
        assertTrue(prompt.rules().contains("\"Partners\""));
        assertTrue(prompt.rules().contains("\"How the business works, start to end\""));
        assertTrue(prompt.ownerPrompt().contains("11B. CLIENTS, PARTNERS & THE BUSINESS CYCLE"));
        assertTrue(prompt.ownerPrompt().contains("LATEST BIG NEWS ONLY"));
    }

    @Test
    void groqWritesWhenGeminiFails() {
        gemini.behaviour = prompt -> {
            throw new AiProviderException("Gemini is busy");
        };

        service(gemini, groq).requestAnalysis(SectorMarket.INDIA, new StockAnalysisRequest("TCS", null, null, null, null),
                AiProviderChoice.AUTO);

        assertEquals(AiProvider.GROQ, saved.get(0).getProvider());
        assertNull(saved.get(0).getCompanyName());
    }

    @Test
    void aRateLimitPausesTheProviderAndTheReasonIsShown() {
        gemini.behaviour = prompt -> {
            throw AiProviderException.rateLimit("Gemini reached its free limit", null, null);
        };
        StockAnalysisService service = service(gemini);

        service.requestAnalysis(SectorMarket.US, apple(), AiProviderChoice.GEMINI);

        assertEquals("Gemini reached its free limit", service.getAnalyses(SectorMarket.US, "AAPL").failures().get(0).message());
        ResearchRejectedException refusal = assertThrows(ResearchRejectedException.class,
                () -> service.requestAnalysis(SectorMarket.US, apple(), AiProviderChoice.GEMINI));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, refusal.getStatus());
    }

    @Test
    void refusesWithoutAnApiKey() {
        StockAnalysisService service = service(new FakeClient(AiProvider.GEMINI, false), new FakeClient(AiProvider.GROQ, false));

        ResearchRejectedException refusal = assertThrows(ResearchRejectedException.class,
                () -> service.requestAnalysis(SectorMarket.US, apple(), AiProviderChoice.AUTO));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, refusal.getStatus());
        assertTrue(saved.isEmpty());
    }

    @Test
    void asksForTheOrderBookInTheMarketsUnitAndForNumbersThatCanBeDrawn() {
        StockAnalysisPromptFactory factory = new StockAnalysisPromptFactory(JsonMapper.builderWithJackson2Defaults().build(), key -> "");
        StockAnalysisRequest facts = new StockAnalysisRequest("LT", "Larsen", "", "", "");

        SectorAnalysisPrompt india = factory.createPrompt(SectorMarket.INDIA, facts);

        assertTrue(india.request().contains("order book amounts in rupees crore"));
        assertTrue(factory.createPrompt(SectorMarket.US, facts).request().contains("order book amounts in US$ billion"));
        assertTrue(india.rules().contains("orderBook:"));
        assertTrue(india.rules().contains("draws charts from table numbers"));
        assertTrue(india.schema().get("properties").has("orderBook"));
    }

    @Test
    void keepsAnOrderBookThatSaysAnythingAndDropsAnEmptyOne() {
        StockAnalysisParser parser = new StockAnalysisParser(JsonMapper.builderWithJackson2Defaults().build());

        assertEquals(12.5, parser.parse("""
                {"summary":"S","orderBook":{"amount":12.5,"asOf":"FY26","history":[{"period":"FY25","amount":10}],
                "yearsOfRevenue":2.1,"percentOfMarketValue":40,"note":""}}""").orderBook().amount());
        assertNull(parser.parse("""
                {"summary":"S","orderBook":{"amount":null,"asOf":"","history":[],"yearsOfRevenue":null,
                "percentOfMarketValue":null,"note":""}}""").orderBook());
    }
}
