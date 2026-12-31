package com.stocknews.mutualfund;

import com.stocknews.ai.AiApiCallRepository;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderChoice;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.ResearchProperties;
import com.stocknews.ai.ResearchTaskRunner;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPart;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.stocknews.common.exception.ResearchRejectedException;
import com.stocknews.common.exception.ResourceNotFoundException;
import com.stocknews.prompt.PromptFiles;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.stocknews.mutualfund.MutualFundAnalysisDtos.AnalysesResponse;
import com.stocknews.mutualfund.MutualFundAnalysisDtos.Content;
import com.stocknews.mutualfund.MutualFundAnalysisDtos.SubjectKind;
import com.stocknews.mutualfund.MutualFundCatalogDtos.AmcInfo;
import com.stocknews.mutualfund.MutualFundCatalogDtos.CategoryInfo;
import com.stocknews.mutualfund.MutualFundCatalogDtos.CategoryRow;
import com.stocknews.mutualfund.MutualFundCatalogDtos.FundDetail;
import com.stocknews.mutualfund.MutualFundCatalogDtos.FundRow;
import com.stocknews.mutualfund.MutualFundCatalogDtos.Group;
import com.stocknews.mutualfund.MutualFundCatalogDtos.GroupsResponse;
import com.stocknews.mutualfund.MutualFundCatalogDtos.Holding;
import com.stocknews.mutualfund.MutualFundCatalogDtos.Manager;
import com.stocknews.mutualfund.MutualFundCatalogDtos.Returns;
import com.stocknews.mutualfund.MutualFundCatalogDtos.Share;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MutualFundAnalysisTest {
    private static final String ANSWER = """
            {"summary":"A flexi cap fund with foreign stocks.","whatItIs":"Invests across sizes.",
             "keyFacts":[{"label":"Expense ratio","value":"0.68%","note":""},{"label":"","value":"x","note":""}],
             "funds":[{"name":"","amc":"","note":""}],"portfolio":"Mostly large caps.",
             "performance":{"asOf":"2026","summary":"Beat its category.","risk":[{"label":"Sharpe","value":"0.72","note":""}]},
             "drivers":[{"title":"Rates","effect":"sideways","impact":"high","detail":""}],
             "risks":[{"title":"Currency","level":"extreme","detail":""}],
             "alternatives":[{"name":"HDFC Flexi Cap","amc":"HDFC","note":""}],
             "suitability":"Five years or more.","taxation":"Equity taxation.",
             "verdict":{"attractiveness":"high","riskLevel":"very_high","cost":"low","opportunity":"?",
                        "researchFurther":["Overseas limit"],"avoid":[" "],"reasoning":"ok"},"notes":""}""";

    private final ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().build();
    private final MutualFundAnalysisParser parser = new MutualFundAnalysisParser(objectMapper);
    private final MfAnalysisRepository repository = mock(MfAnalysisRepository.class);
    private final AiApiCallRepository callRepository = mock(AiApiCallRepository.class);
    private final ResearchTaskRunner runner = mock(ResearchTaskRunner.class);
    private final MutualFundCatalogService catalog = mock(MutualFundCatalogService.class);
    private final List<MfAnalysis> saved = new ArrayList<>();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC);
    private FakeClient gemini;

    private static final class FakeClient implements SectorAnalysisClient {
        private final AiProvider provider;
        private Function<SectorAnalysisPrompt, SectorAnalysisAnswer> behaviour;
        private final List<SectorAnalysisPrompt> prompts = new ArrayList<>();

        FakeClient(AiProvider provider) {
            this.provider = provider;
            this.behaviour = prompt -> new SectorAnalysisAnswer(provider + "-model", ANSWER);
        }

        @Override public AiProvider provider() { return provider; }
        @Override public boolean isConfigured() { return true; }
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
        }).when(runner).run(any());
        when(repository.save(any())).thenAnswer(invocation -> {
            MfAnalysis analysis = invocation.getArgument(0);
            saved.remove(analysis);
            saved.add(analysis);
            return analysis;
        });
        when(repository.findBySubjectKey(any())).thenAnswer(invocation -> saved.stream()
                .filter(analysis -> analysis.getSubjectKey().equals(invocation.getArgument(0))).toList());
        when(repository.findBySubjectKeyAndProvider(any(), any())).thenAnswer(invocation -> saved.stream()
                .filter(analysis -> analysis.getSubjectKey().equals(invocation.getArgument(0))
                        && analysis.getProvider() == invocation.getArgument(1))
                .findFirst());
        when(catalog.getFund("122639")).thenReturn(fund());
        when(catalog.getFund("1")).thenThrow(new ResourceNotFoundException("No mutual fund with scheme code 1"));
        when(catalog.getGroups()).thenReturn(new GroupsResponse(List.of(new Group("Equity", 2, List.of(
                new CategoryRow("equity-flexi-cap", "Equity", "Flexi Cap", "Any size", 2, new BigDecimal("150000"))))),
                2, null));
        when(catalog.findFunds(any(), any(), any(), any(), any(), any(Boolean.class), any(Integer.class), any(Integer.class)))
                .thenReturn(new com.stocknews.mutualfund.MutualFundCatalogDtos.FundPage(List.of(row("Parag Parikh Flexi Cap",
                        "1.0"), row("HDFC Flexi Cap", "3.0")), 0, 500, 2));
        gemini = new FakeClient(AiProvider.GEMINI);
    }

    private MutualFundAnalysisService service(SectorAnalysisClient... clients) {
        ResearchProperties properties = new ResearchProperties();
        return new MutualFundAnalysisService(repository, callRepository,
                new MutualFundAnalysisPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), properties)::read), parser,
                catalog, runner, properties, objectMapper, List.of(clients), clock, org.mockito.Mockito.mock(com.stocknews.ai.RawAnswers.class));
    }

    @Test
    void parserKeepsUsableEntriesAndFixesUnknownLevels() {
        Content content = parser.parse(ANSWER);

        assertEquals(2, content.keyFacts().size());
        assertTrue(content.funds().isEmpty());
        assertEquals("NEUTRAL", content.drivers().get(0).effect());
        assertEquals("HIGH", content.drivers().get(0).impact());
        assertEquals("MEDIUM", content.risks().get(0).level());
        assertEquals("VERY_HIGH", content.verdict().riskLevel());
        assertEquals("MEDIUM", content.verdict().opportunity());
        assertEquals(List.of(), content.verdict().avoid());
        assertThrows(AiProviderException.class, () -> parser.parse("{\"summary\":\"\"}"));
        assertThrows(AiProviderException.class, () -> parser.parse("nope"));
    }

    @Test
    void aFundAnalysisGivesTheCatalogsFiguresAsFactsAndIsSavedUnderTheSchemeCode() {
        AnalysesResponse response = service(gemini).requestAnalysis(SubjectKind.FUND, "122639", AiProviderChoice.AUTO);

        assertEquals(List.of(AiProvider.GEMINI), response.pending());
        String request = gemini.prompts.get(0).request();
        assertTrue(request.contains("- Expense ratio %: 0.68"));
        assertTrue(request.contains("- Returns % (1y, 3y, 5y, 10y, since launch): 12, 12.23, n/a, n/a, n/a"));
        assertTrue(request.contains("HDFC Bank Ltd 8.59"));
        assertTrue(request.contains("- Managers: Mansi Kariya"));
        assertFalse(request.contains("Lock-in"), "missing values are left out");
        assertTrue(request.contains("PPFAS Mutual Fund"));
        assertFalse(gemini.prompts.get(0).ownerPrompt().contains("{{"));
        assertEquals("fund:122639", saved.get(0).getSubjectKey());
        assertEquals("A flexi cap fund with foreign stocks.",
                service(gemini).getAnalyses(SubjectKind.FUND, "122639").analyses().get(0).content().summary());
    }

    @Test
    void aCategoryAnalysisNamesItsLargestFundsAndAverages() {
        service(gemini).requestAnalysis(SubjectKind.CATEGORY, "equity-flexi-cap", AiProviderChoice.AUTO);

        String request = gemini.prompts.get(0).request();
        assertTrue(request.contains("Flexi Cap funds"));
        assertTrue(request.contains("- Average expense ratio %: 2"));
        assertTrue(request.contains("Parag Parikh Flexi Cap (PPFAS Mutual Fund"));
        assertTrue(gemini.prompts.get(0).schema().get("properties").has("funds"));
        assertEquals("category:equity-flexi-cap", saved.get(0).getSubjectKey());
    }

    @Test
    void anUnknownSubjectIsNotFoundAndCallsNoProvider() {
        MutualFundAnalysisService service = service(gemini);

        assertThrows(ResourceNotFoundException.class, () -> service.getAnalyses(SubjectKind.FUND, "1"));
        assertThrows(ResourceNotFoundException.class,
                () -> service.requestAnalysis(SubjectKind.CATEGORY, "debt-liquid", AiProviderChoice.AUTO));
        assertTrue(gemini.prompts.isEmpty());
    }

    @Test
    void aRateLimitPausesTheProvider() {
        gemini.behaviour = prompt -> {
            throw AiProviderException.rateLimit("Gemini reached its free limit", null, null);
        };
        MutualFundAnalysisService service = service(gemini);

        service.requestAnalysis(SubjectKind.FUND, "122639", AiProviderChoice.GEMINI);

        assertEquals("Gemini reached its free limit",
                service.getAnalyses(SubjectKind.FUND, "122639").failures().get(0).message());
        ResearchRejectedException refusal = assertThrows(ResearchRejectedException.class,
                () -> service.requestAnalysis(SubjectKind.FUND, "122639", AiProviderChoice.GEMINI));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, refusal.getStatus());
    }

    private static FundRow row(String name, String expense) {
        return new FundRow("1", name, name, "PPFAS", "PPFAS Mutual Fund", "equity-flexi-cap", "Flexi Cap", "Equity",
                new BigDecimal("75000"), new BigDecimal(expense), new BigDecimal("10"), null, null, null, null, null,
                null, null, null);
    }

    private static FundDetail fund() {
        Returns returns = new Returns(null, null, null, null, null, new BigDecimal("12"), new BigDecimal("12.23"),
                null, null, null, null, null, null, new BigDecimal("0.72"), null, null, null, null, null, null, null,
                null, null, null);
        return new FundDetail("122639", "slug", "Parag Parikh Flexi Cap Fund Direct Growth", "Parag Parikh Flexi Cap",
                "INF879O01027", "Direct", "Growth",
                new AmcInfo("PPFAS", "PPFAS Mutual Fund", null, 23, null, null, null, 6),
                new CategoryInfo("equity-flexi-cap", "Equity", "Flexi Cap", null, null, null),
                new BigDecimal("93.1"), LocalDate.of(2026, 12, 11), new BigDecimal("130000"), new BigDecimal("0.68"),
                null, null, "NIFTY 500 TRI", "Very High", 6, 5, null, null, null, null, null, null, true, false,
                returns, List.of(new Manager("Mansi Kariya", null, null, null)), List.of(),
                List.of(new Holding("HDFC Bank Ltd", "Financial", null, "Equity", null, new BigDecimal("8.59"), null, null)),
                List.of(new Share("Financial", new BigDecimal("8.59"))), List.of(), null, null);
    }
}
