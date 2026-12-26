package com.stocknews.screener;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.stocknews.ai.AiApiCallRepository;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderChoice;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.ResearchProperties;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPart;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.stocknews.common.exception.ResearchRejectedException;
import com.stocknews.prompt.PromptFiles;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ScreenerTest {
    private static final String ANSWER = """
            {"summary":"Large software companies with steady returns.",
             "stocks":[
               {"symbol":"msft","name":"Microsoft","sector":"Technology","industry":"Software","marketCap":"3.1T",
                "peRatio":33.5,"roePercent":35,"debtToEquity":0.4,"dividendYield":0.8,"reason":"High returns."},
               {"symbol":"MSFT","name":"Microsoft again","sector":"","industry":"","marketCap":"","peRatio":null,
                "roePercent":null,"debtToEquity":null,"dividendYield":null,"reason":""},
               {"symbol":"","name":"No ticker","sector":"","industry":"","marketCap":"","peRatio":null,
                "roePercent":null,"debtToEquity":null,"dividendYield":null,"reason":""},
               {"symbol":"ADBE","name":"Adobe","sector":"Technology","industry":"Software","marketCap":"200B",
                "peRatio":null,"roePercent":null,"debtToEquity":null,"dividendYield":null,"reason":"Cash rich."}],
             "notes":"Figures are estimates."}""";

    private final ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().build();
    private final ScreenerParser parser = new ScreenerParser(objectMapper);
    private final ScreenerResultRepository repository = mock(ScreenerResultRepository.class);
    private final AiApiCallRepository callRepository = mock(AiApiCallRepository.class);
    private final List<ScreenerResult> saved = new ArrayList<>();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC);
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
        when(repository.save(any(ScreenerResult.class))).thenAnswer(invocation -> {
            ScreenerResult result = invocation.getArgument(0);
            saved.removeIf(old -> old.getProvider() == result.getProvider());
            saved.add(result);
            return result;
        });
        when(repository.findByScreenKey(any())).thenAnswer(invocation -> List.copyOf(saved));
        when(repository.findByScreenKeyAndProvider(any(), any())).thenAnswer(invocation ->
                saved.stream().filter(result -> result.getProvider() == invocation.getArgument(1)).findFirst());
        gemini = new FakeClient(AiProvider.GEMINI, true);
        groq = new FakeClient(AiProvider.GROQ, true);
    }

    private ScreenerPromptFactory factory(ResearchProperties properties) {
        return new ScreenerPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), properties)::read);
    }

    private ScreenerService service(SectorAnalysisClient... clients) {
        ResearchProperties properties = new ResearchProperties();
        return new ScreenerService(repository, callRepository, factory(properties), parser, properties, objectMapper,
                List.of(clients), clock, org.mockito.Mockito.mock(com.stocknews.ai.RawAnswers.class));
    }

    private static ScreenerRequest request() {
        return new ScreenerRequest(ScreenerMarket.US, "Technology", "Software", null, "Under 25", "Above 15%", null,
                null, null, null, "cash rich");
    }

    @Test
    void parserKeepsFirstOfEachTickerAndDropsOnlyEmptyRows() {
        ScreenerContent content = parser.parse(ANSWER);

        assertEquals(List.of("MSFT", "", "ADBE"), content.stocks().stream().map(ScreenerContent.Stock::symbol).toList());
        assertEquals("Microsoft", content.stocks().get(0).name());
        assertEquals(33.5, content.stocks().get(0).peRatio());
        assertNull(content.stocks().get(2).peRatio());
    }

    @Test
    void parserKeepsEveryStockTheAnswerNames() {
        StringBuilder rows = new StringBuilder();
        for (int index = 0; index < 20; index++) {
            rows.append(index > 0 ? "," : "").append("{\"symbol\":\"T").append(index).append("\",\"name\":\"N\"}");
        }

        ScreenerContent content = parser.parse("{\"summary\":\"s\",\"stocks\":[" + rows + "]}");

        assertEquals(20, content.stocks().size());
    }

    @Test
    void parserRejectsAnAnswerWithNothingUsable() {
        assertThrows(AiProviderException.class, () -> parser.parse("{\"summary\":\" \",\"stocks\":[]}"));
        assertThrows(AiProviderException.class, () -> parser.parse("not json"));
        assertThrows(AiProviderException.class, () -> parser.parse("{\"summary\":\"cut off\",\"stocks\":[{\"sym"));
    }

    @Test
    void parserAcceptsAnEmptyListWithAnExplanation() {
        ScreenerContent content = parser.parse("{\"summary\":\"No company fits.\",\"stocks\":[]}");

        assertTrue(content.stocks().isEmpty());
    }

    @Test
    void promptListsOnlyTheChosenFiltersAsDataAndStaysUnderGroqsLimit() {
        SectorAnalysisPrompt prompt = factory(new ResearchProperties()).createPrompt(request());

        assertTrue(prompt.request().contains("- Sector: Technology"));
        assertTrue(prompt.request().contains("- Other wishes: cash rich"));
        assertFalse(prompt.request().contains("Market cap"));
        assertTrue(prompt.ownerPrompt().contains("- Return on equity (ROE): Above 15%"));
        assertFalse(prompt.ownerPrompt().contains("{{"));
        assertTrue(prompt.schema().get("properties").has("stocks"));
        assertTrue(prompt.instructions().length() + prompt.request().length() < 6000);
    }

    @Test
    void promptSaysAnyCompanyWhenNothingIsChosen() {
        ScreenerRequest none = new ScreenerRequest(ScreenerMarket.INDIA, " ", null, null, null, null, null, null,
                null, null, null);

        SectorAnalysisPrompt prompt = factory(new ResearchProperties()).createPrompt(none);

        assertTrue(prompt.request().contains("none: any listed company"));
        assertTrue(prompt.request().contains("Indian rupees"));
    }

    @Test
    void sameChoicesGiveTheSameKeyAndAnotherMarketAnotherKey() {
        ScreenerRequest shouting = new ScreenerRequest(ScreenerMarket.US, "TECHNOLOGY", "software", null, "Under  25",
                "Above 15%", null, null, null, null, "Cash rich");

        assertEquals(ScreenerService.keyOf(request()), ScreenerService.keyOf(shouting));
        assertFalse(ScreenerService.keyOf(request()).equals(ScreenerService.keyOf(new ScreenerRequest(
                ScreenerMarket.INDIA, "Technology", "Software", null, "Under 25", "Above 15%", null, null, null, null,
                "cash rich"))));
    }

    @Test
    void screenSavesTheListAndReadingItCallsNoProvider() {
        ScreenerService service = service(gemini, groq);

        ScreenerResultResponse result = service.screen(request(), AiProviderChoice.AUTO);

        assertEquals(AiProvider.GEMINI, result.provider());
        assertEquals(3, result.content().stocks().size());
        assertEquals(1, gemini.prompts.size());
        assertEquals(0, groq.prompts.size());
        List<ScreenerResultResponse> reread = service.getSaved(request());
        assertEquals(1, reread.size());
        assertEquals("GEMINI-model", reread.get(0).model());
        assertEquals(1, gemini.prompts.size());
    }

    @Test
    void screenFallsBackToTheNextProviderAfterAnUnusableAnswer() {
        gemini.behaviour = prompt -> new SectorAnalysisAnswer("m", "not json");

        ScreenerResultResponse result = service(gemini, groq).screen(request(), AiProviderChoice.AUTO);

        assertEquals(AiProvider.GROQ, result.provider());
        assertEquals(1, groq.prompts.size());
    }

    @Test
    void aRateLimitStopsThatProviderForLaterRequests() {
        gemini.behaviour = prompt -> {
            throw AiProviderException.rateLimit("Gemini is busy", null, null);
        };
        ScreenerService service = service(gemini);

        ResearchRejectedException first = assertThrows(ResearchRejectedException.class,
                () -> service.screen(request(), AiProviderChoice.GEMINI));
        ResearchRejectedException second = assertThrows(ResearchRejectedException.class,
                () -> service.screen(request(), AiProviderChoice.GEMINI));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, first.getStatus());
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, second.getStatus());
        assertEquals(1, gemini.prompts.size());
    }

    @Test
    void aProviderWithoutAKeyIsRefusedWith503() {
        ResearchRejectedException refused = assertThrows(ResearchRejectedException.class,
                () -> service(new FakeClient(AiProvider.GEMINI, false)).screen(request(), AiProviderChoice.GEMINI));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, refused.getStatus());
    }

    @Test
    void theSameFiltersAreNotAskedAgainWithinTheCooldown() {
        ScreenerService service = service(gemini);
        service.screen(request(), AiProviderChoice.GEMINI);

        ResearchRejectedException refused = assertThrows(ResearchRejectedException.class,
                () -> service.screen(request(), AiProviderChoice.GEMINI));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, refused.getStatus());
        assertEquals(1, gemini.prompts.size());
    }
}
