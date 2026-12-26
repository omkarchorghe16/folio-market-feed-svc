package com.stocknews.etf;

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
import com.stocknews.common.model.SectorMarket;
import com.stocknews.prompt.PromptFiles;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EtfTypeAnalysisServiceTest {
    private static final String CORE_ANSWER = """
            {"summary":"Gold ETFs hold bullion.","risks":[{"title":"Price swings","level":"HIGH","detail":""}],
             "etfs":[{"name":"Gold BeES","symbol":"GOLDBEES","issuer":"Nippon","expenseRatio":"0.8%","aum":"n/a","note":""}]}""";
    private static final String STOCKS_ANSWER =
            "{\"stocks\":[{\"name\":\"Gold Co\",\"symbol\":\"GOLDCO\",\"capSize\":\"LARGE\",\"weightPercent\":5}]}";
    private static final String EXTRA_ANSWER = """
            {"lifeCycle":{"stage":"MATURE","nature":"HEDGE","reasoning":"Old asset"},
             "costs":{"expenseRatio":"0.5-1%","tracking":"","liquidity":"","hiddenCosts":[]}}""";

    private final EtfTypeAnalysisRepository repository = mock(EtfTypeAnalysisRepository.class);
    private final AiApiCallRepository callRepository = mock(AiApiCallRepository.class);
    private final ResearchTaskRunner runner = mock(ResearchTaskRunner.class);
    private final List<EtfTypeAnalysis> saved = new ArrayList<>();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-06T10:00:00Z"), ZoneOffset.UTC);
    private FakeClient gemini;
    private FakeClient groq;
    private EtfTypeAnalysisService service;

    /** A provider that answers with what the test gives it; Gemini writes all three parts, Groq the first only. */
    private static final class FakeClient implements SectorAnalysisClient {
        private final AiProvider provider;
        private final boolean configured;
        private Function<SectorAnalysisPrompt, SectorAnalysisAnswer> behaviour;
        private final List<SectorAnalysisPrompt> prompts = new ArrayList<>();

        FakeClient(AiProvider provider, boolean configured) {
            this.provider = provider;
            this.configured = configured;
            this.behaviour = prompt -> new SectorAnalysisAnswer(provider + "-model",
                    prompt.schema().get("properties").has("summary") ? CORE_ANSWER
                            : prompt.schema().get("properties").has("stocks") ? STOCKS_ANSWER : EXTRA_ANSWER);
        }

        @Override
        public AiProvider provider() {
            return provider;
        }

        @Override
        public boolean isConfigured() {
            return configured;
        }

        @Override
        public List<SectorAnalysisPart> parts() {
            return provider == AiProvider.GEMINI ? List.of(SectorAnalysisPart.values()) : List.of(SectorAnalysisPart.CORE);
        }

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
        when(repository.save(any(EtfTypeAnalysis.class))).thenAnswer(invocation -> {
            EtfTypeAnalysis analysis = invocation.getArgument(0);
            saved.removeIf(old -> old.getProvider() == analysis.getProvider());
            saved.add(analysis);
            return analysis;
        });
        when(repository.findByMarketAndTypeKey(any(), any())).thenAnswer(invocation -> List.copyOf(saved));
        when(repository.findByMarketAndTypeKeyAndProvider(any(), any(), any())).thenAnswer(invocation ->
                saved.stream().filter(analysis -> analysis.getProvider() == invocation.getArgument(2)).findFirst());
        gemini = new FakeClient(AiProvider.GEMINI, true);
        groq = new FakeClient(AiProvider.GROQ, true);
        service = build(gemini, groq);
    }

    private EtfTypeAnalysisService build(SectorAnalysisClient... clients) {
        ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().build();
        ResearchProperties properties = new ResearchProperties();
        return new EtfTypeAnalysisService(repository, callRepository,
                new EtfTypeAnalysisPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), properties)::read),
                new EtfTypeAnalysisParser(objectMapper), runner, properties, objectMapper, List.of(clients), clock, org.mockito.Mockito.mock(com.stocknews.ai.RawAnswers.class));
    }

    @Test
    void geminiWritesAllPartsAndTheyAreSavedTogether() {
        EtfTypeAnalysesResponse response = service.requestAnalysis(SectorMarket.INDIA, "Gold", List.of("GOLDBEES"),
                AiProviderChoice.AUTO);

        assertEquals(List.of(AiProvider.GEMINI), response.pending());
        assertEquals(3, gemini.prompts.size());
        assertEquals(0, groq.prompts.size());
        assertTrue(gemini.prompts.get(0).request().contains("- ETF type: Gold"));
        assertTrue(gemini.prompts.get(0).request().contains("GOLDBEES"));
        EtfTypeAnalysesResponse after = service.getAnalyses(SectorMarket.INDIA, "Gold");
        assertEquals(List.of(), after.pending());
        assertEquals(List.of(), after.failures());
        assertEquals("Gold ETFs hold bullion.", after.analyses().get(0).content().summary());
        assertEquals("MATURE", after.analyses().get(0).content().lifeCycle().stage());
        assertEquals("GEMINI-model", after.analyses().get(0).model());
        assertEquals("GOLDCO", after.analyses().get(0).content().stocks().get(0).symbol());
        assertEquals("gold", saved.get(0).getTypeKey());
        assertEquals("Gold", saved.get(0).getTypeName());
        verify(callRepository, org.mockito.Mockito.times(3)).save(any());
    }

    @Test
    void groqWritesTheFirstPartOnly() {
        service.requestAnalysis(SectorMarket.US, "Gold", List.of(), AiProviderChoice.GROQ);

        assertEquals(1, groq.prompts.size());
        EtfTypeAnalysesResponse after = service.getAnalyses(SectorMarket.US, "Gold");
        assertEquals("Gold ETFs hold bullion.", after.analyses().get(0).content().summary());
        assertEquals(null, after.analyses().get(0).content().lifeCycle());
        assertEquals(List.of(), after.failures());
    }

    @Test
    void asksGroqWhenGeminiGivesNothing() {
        gemini.behaviour = prompt -> {
            throw new AiProviderException("Gemini is busy");
        };

        service.requestAnalysis(SectorMarket.US, "Gold", List.of(), AiProviderChoice.AUTO);

        EtfTypeAnalysesResponse after = service.getAnalyses(SectorMarket.US, "Gold");
        assertEquals(List.of(AiProvider.GROQ), after.analyses().stream().map(a -> a.provider()).toList());
        assertEquals(List.of(), after.failures());
        assertEquals(List.of(), after.pending());
    }

    @Test
    void savesTheFirstPartAndSaysSoWhenTheSecondFails() {
        gemini.behaviour = prompt -> {
            if (prompt.schema().get("properties").has("summary")) {
                return new SectorAnalysisAnswer("GEMINI-model", CORE_ANSWER);
            }
            throw new AiProviderException("Gemini timed out");
        };

        service.requestAnalysis(SectorMarket.US, "Gold", List.of(), AiProviderChoice.GEMINI);

        EtfTypeAnalysesResponse after = service.getAnalyses(SectorMarket.US, "Gold");
        assertEquals("Gold ETFs hold bullion.", after.analyses().get(0).content().summary());
        assertEquals(null, after.analyses().get(0).content().lifeCycle());
        assertEquals("Saved without some sections: Gemini timed out", after.failures().get(0).message());
    }

    @Test
    void keepsASavedFullAnalysisWhenTheSecondPartFailsAgain() {
        service.requestAnalysis(SectorMarket.US, "Gold", List.of(), AiProviderChoice.GEMINI);
        EtfTypeAnalysis before = saved.get(0);
        before.setGeneratedAt(clock.instant().minusSeconds(3600));
        gemini.behaviour = prompt -> {
            if (prompt.schema().get("properties").has("summary")) {
                return new SectorAnalysisAnswer("GEMINI-model", "{\"summary\":\"New short one.\"}");
            }
            throw new AiProviderException("Gemini timed out");
        };

        service.requestAnalysis(SectorMarket.US, "gold ", List.of(), AiProviderChoice.GEMINI);

        EtfTypeAnalysesResponse after = service.getAnalyses(SectorMarket.US, "Gold");
        assertEquals("Gold ETFs hold bullion.", after.analyses().get(0).content().summary());
        assertTrue(after.failures().get(0).message().startsWith("Some sections could not be written: Gemini timed out"));
    }

    @Test
    void pausesAProviderThatSaidItIsRateLimited() {
        gemini.behaviour = prompt -> {
            throw AiProviderException.rateLimit("Gemini rate limit", Duration.ofMinutes(10), null);
        };
        service.requestAnalysis(SectorMarket.US, "Gold", List.of(), AiProviderChoice.GEMINI);

        ResearchRejectedException exception = assertThrows(ResearchRejectedException.class,
                () -> service.requestAnalysis(SectorMarket.US, "Gold", List.of(), AiProviderChoice.GEMINI));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, exception.getStatus());
        assertTrue(exception.getMessage().contains("10 minutes"));
    }

    @Test
    void refusesWhenTheChosenProviderHasNoKeyAndStartsNothing() {
        service = build(new FakeClient(AiProvider.GEMINI, false), groq);

        ResearchRejectedException exception = assertThrows(ResearchRejectedException.class,
                () -> service.requestAnalysis(SectorMarket.US, "Gold", List.of(), AiProviderChoice.GEMINI));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        verify(runner, never()).run(any(Runnable.class));
    }

    @Test
    void refusesAFreshAnalysisAskedForAgainAtOnce() {
        service.requestAnalysis(SectorMarket.US, "Gold", List.of(), AiProviderChoice.GEMINI);
        saved.get(0).setGeneratedAt(clock.instant());

        ResearchRejectedException exception = assertThrows(ResearchRejectedException.class,
                () -> service.requestAnalysis(SectorMarket.US, "Gold", List.of(), AiProviderChoice.GEMINI));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, exception.getStatus());
        assertEquals(3, gemini.prompts.size());
    }

    @Test
    void readingNeverCallsAProvider() {
        service.getAnalyses(SectorMarket.INDIA, "Nifty 50");

        verify(callRepository, never()).save(any());
        assertEquals(0, gemini.prompts.size() + groq.prompts.size());
        verify(repository).findByMarketAndTypeKey(eq(SectorMarket.INDIA), eq("nifty 50"));
    }

    @Test
    void treatsNamesThatDifferInCaseOrSpacingAsOneType() {
        assertEquals("banking (nifty bank / top 10 banks)",
                EtfTypeAnalysisService.keyOf("  Banking (Nifty   Bank / Top 10 Banks) "));
    }
}
