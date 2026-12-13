package com.stocknews.crypto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPart;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.stocknews.config.ResearchProperties;
import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.CryptoAnalysesResponse;
import com.stocknews.dto.CryptoAnalysisContent;
import com.stocknews.dto.CryptoAnalysisRequest;
import com.stocknews.dto.CryptoSubjectKind;
import com.stocknews.exception.ResearchRejectedException;
import com.stocknews.model.AiProvider;
import com.stocknews.model.CryptoAnalysis;
import com.stocknews.repository.AiApiCallRepository;
import com.stocknews.repository.CryptoAnalysisRepository;
import com.stocknews.research.ResearchTaskRunner;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CryptoAnalysisTest {
    private static final String ANSWER = """
            {"summary":"Solana is a fast layer 1 network.","whatItIs":"A blockchain.","useCases":["Payments"," "],
             "stats":[{"label":"Rank","value":"5","note":"as of 2025"},{"label":"","value":"x","note":""}],
             "risks":[{"title":"Outages","level":"extreme","detail":""},{"title":"","level":"LOW","detail":""}],
             "performance":{"asOf":"2025","returns":[{"period":"1y","percent":null},{"period":"","percent":3}],"risk":[],"notes":""},
             "verdict":{"attractiveness":"high","riskLevel":"nonsense","maturity":"GROWING","opportunity":"MEDIUM",
                        "researchFurther":["Fees"],"avoid":[],"reasoning":"ok"}}""";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final CryptoAnalysisParser parser = new CryptoAnalysisParser(objectMapper);
    private final CryptoAnalysisRepository repository = mock(CryptoAnalysisRepository.class);
    private final AiApiCallRepository callRepository = mock(AiApiCallRepository.class);
    private final ResearchTaskRunner runner = mock(ResearchTaskRunner.class);
    private final List<CryptoAnalysis> saved = new ArrayList<>();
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
        doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(0)).run();
            return null;
        }).when(runner).run(any(Runnable.class));
        when(repository.save(any(CryptoAnalysis.class))).thenAnswer(invocation -> {
            CryptoAnalysis analysis = invocation.getArgument(0);
            saved.removeIf(old -> old.getProvider() == analysis.getProvider());
            saved.add(analysis);
            return analysis;
        });
        when(repository.findBySubjectKey(any())).thenAnswer(invocation -> List.copyOf(saved));
        when(repository.findBySubjectKeyAndProvider(any(), any())).thenAnswer(invocation ->
                saved.stream().filter(analysis -> analysis.getProvider() == invocation.getArgument(1)).findFirst());
        gemini = new FakeClient(AiProvider.GEMINI, true);
        groq = new FakeClient(AiProvider.GROQ, true);
    }

    private CryptoAnalysisService service(SectorAnalysisClient... clients) {
        ResearchProperties properties = new ResearchProperties();
        return new CryptoAnalysisService(repository, callRepository,
                new CryptoAnalysisPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), properties)::read), parser, runner,
                properties, objectMapper, List.of(clients), clock);
    }

    private static CryptoAnalysisRequest coin() {
        return new CryptoAnalysisRequest(CryptoSubjectKind.COIN, "Solana", "sol", List.of());
    }

    @Test
    void parserKeepsUsableEntriesAndFixesUnknownLevels() {
        CryptoAnalysisContent content = parser.parse(ANSWER);

        assertEquals(List.of("Payments"), content.useCases());
        assertEquals(1, content.stats().size());
        assertEquals(1, content.risks().size());
        assertEquals("MEDIUM", content.risks().get(0).level());
        assertEquals(1, content.performance().returns().size());
        assertEquals("HIGH", content.verdict().attractiveness());
        assertEquals("VERY_HIGH", content.verdict().riskLevel());
    }

    @Test
    void parserRejectsAnAnswerWithoutSummaryAndText() {
        assertThrows(AiProviderException.class, () -> parser.parse("{\"summary\":\" \"}"));
        assertThrows(AiProviderException.class, () -> parser.parse("not json"));
    }

    @Test
    void promptNamesTheCoinAndTheGroupsCoinsAsData() {
        CryptoAnalysisPromptFactory factory = new CryptoAnalysisPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), new ResearchProperties())::read);

        SectorAnalysisPrompt coin = factory.createPrompt(CryptoSubjectKind.COIN, "Solana", "SOL", List.of());
        SectorAnalysisPrompt group = factory.createPrompt(CryptoSubjectKind.GROUP, "DeFi", null, List.of("UNI", "AAVE"));

        assertTrue(coin.request().contains("Ticker: SOL"));
        assertTrue(coin.ownerPrompt().contains("Solana"));
        assertTrue(group.request().contains("UNI, AAVE"));
        assertTrue(group.request().contains("group of cryptocurrencies"));
        assertTrue(coin.schema().get("properties").has("summary"));
    }

    @Test
    void geminiWritesAndTheAnalysisIsSavedUnderTheTicker() {
        CryptoAnalysesResponse response = service(gemini, groq).requestAnalysis(coin(), AiProviderChoice.AUTO);

        assertEquals(List.of(AiProvider.GEMINI), response.pending());
        assertEquals(1, gemini.prompts.size());
        assertEquals(0, groq.prompts.size());
        assertEquals("coin:SOL", saved.get(0).getSubjectKey());
        CryptoAnalysesResponse after = service(gemini, groq).getAnalyses(CryptoSubjectKind.COIN, "Solana", "SOL");
        assertEquals("Solana is a fast layer 1 network.", after.analyses().get(0).content().summary());
        assertEquals("GEMINI-model", after.analyses().get(0).model());
    }

    @Test
    void groqWritesWhenGeminiFails() {
        gemini.behaviour = prompt -> {
            throw new AiProviderException("Gemini is busy");
        };
        CryptoAnalysisService service = service(gemini, groq);

        service.requestAnalysis(new CryptoAnalysisRequest(CryptoSubjectKind.GROUP, "  DeFi  ", null, List.of("UNI")),
                AiProviderChoice.AUTO);

        assertEquals("group:defi", saved.get(0).getSubjectKey());
        assertEquals(AiProvider.GROQ, saved.get(0).getProvider());
    }

    @Test
    void refusesWithoutAnApiKey() {
        CryptoAnalysisService service = service(new FakeClient(AiProvider.GEMINI, false), new FakeClient(AiProvider.GROQ, false));

        ResearchRejectedException refusal = assertThrows(ResearchRejectedException.class,
                () -> service.requestAnalysis(coin(), AiProviderChoice.AUTO));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, refusal.getStatus());
    }
}
