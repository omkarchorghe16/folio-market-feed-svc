package com.stocknews.ipo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPart;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.stocknews.config.ResearchProperties;
import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.IpoAnalysesResponse;
import com.stocknews.dto.IpoListing;
import com.stocknews.exception.ResearchRejectedException;
import com.stocknews.exception.ResourceNotFoundException;
import com.stocknews.model.AiProvider;
import com.stocknews.model.IpoAnalysis;
import com.stocknews.model.SectorMarket;
import com.stocknews.repository.AiApiCallRepository;
import com.stocknews.repository.IpoAnalysisRepository;
import com.stocknews.research.ResearchTaskRunner;
import com.stocknews.prompt.PromptFiles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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

class IpoAnalysisServiceTest {
    private static final String ANSWER = """
            {"summary":"A maker of pumps.","businessModel":"Sells pumps.",
             "verdict":{"riskLevel":"HIGH","suitedFor":"Experienced investors","reasoning":"Small and new."}}""";

    private final IpoService ipoService = mock(IpoService.class);
    private final IpoAnalysisRepository repository = mock(IpoAnalysisRepository.class);
    private final AiApiCallRepository callRepository = mock(AiApiCallRepository.class);
    private final ResearchTaskRunner runner = mock(ResearchTaskRunner.class);
    private final List<IpoAnalysis> saved = new ArrayList<>();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-06T10:00:00Z"), ZoneOffset.UTC);
    private FakeClient gemini;
    private FakeClient groq;
    private IpoAnalysisService service;

    /** A provider that answers with what the test gives it. */
    private static final class FakeClient implements SectorAnalysisClient {
        private final AiProvider provider;
        private final boolean configured;
        private Function<SectorAnalysisPrompt, SectorAnalysisAnswer> behaviour;
        private int calls;
        private SectorAnalysisPrompt lastPrompt;

        FakeClient(AiProvider provider, boolean configured) {
            this.provider = provider;
            this.configured = configured;
            this.behaviour = prompt -> new SectorAnalysisAnswer(provider + "-model", ANSWER);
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
            return List.of(SectorAnalysisPart.CORE);
        }

        @Override
        public SectorAnalysisAnswer fetchAnalysis(SectorAnalysisPrompt prompt) {
            calls++;
            lastPrompt = prompt;
            return behaviour.apply(prompt);
        }
    }

    @BeforeEach
    void setUp() {
        doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(0)).run();
            return null;
        }).when(runner).run(any(Runnable.class));
        when(repository.save(any(IpoAnalysis.class))).thenAnswer(invocation -> {
            IpoAnalysis analysis = invocation.getArgument(0);
            saved.removeIf(old -> old.getProvider() == analysis.getProvider());
            saved.add(analysis);
            return analysis;
        });
        when(repository.findByMarketAndIpoKey(any(), any())).thenAnswer(invocation -> List.copyOf(saved));
        when(repository.findByMarketAndIpoKeyAndProvider(any(), any(), any())).thenAnswer(invocation ->
                saved.stream().filter(analysis -> analysis.getProvider() == invocation.getArgument(2)).findFirst());
        gemini = new FakeClient(AiProvider.GEMINI, true);
        groq = new FakeClient(AiProvider.GROQ, true);
        service = build(gemini, groq);
    }

    private IpoAnalysisService build(SectorAnalysisClient... clients) {
        ObjectMapper objectMapper = new ObjectMapper();
        ResearchProperties properties = new ResearchProperties();
        return new IpoAnalysisService(ipoService, repository, callRepository,
                new IpoAnalysisPromptFactory(objectMapper,
                new PromptFiles(new DefaultResourceLoader(), properties)::read),
                new IpoAnalysisParser(objectMapper), runner, properties, objectMapper, List.of(clients), clock);
    }

    private static IpoListing usListing(String id) {
        return new IpoListing("US", id, "ACME", "Acme Pumps Inc.", "expected", "NASDAQ", null, null,
                LocalDate.of(2026, 12, 10), null, new BigDecimal("14"), new BigDecimal("16"), 5_000_000L,
                new BigDecimal("80000000"), "USD", null, null);
    }

    @Test
    void savesGeminisAnalysisAndShowsTheRequestAsRunning() {
        when(ipoService.listUsIpos(null, null)).thenReturn(List.of(usListing("ACME")));

        IpoAnalysesResponse response = service.requestAnalysis(SectorMarket.US, "ACME", AiProviderChoice.AUTO);

        assertEquals(List.of(AiProvider.GEMINI), response.pending());
        assertEquals(1, gemini.calls);
        assertEquals(0, groq.calls);
        assertTrue(gemini.lastPrompt.request().contains("- Company: Acme Pumps Inc."));
        assertTrue(gemini.lastPrompt.request().contains("- Offer size (USD million): 80.00"));
        IpoAnalysesResponse after = service.getAnalyses(SectorMarket.US, "ACME");
        assertEquals(List.of(), after.pending());
        assertEquals(AiProvider.GEMINI, after.analyses().get(0).provider());
        assertEquals("A maker of pumps.", after.analyses().get(0).content().summary());
        assertEquals("GEMINI-model", after.analyses().get(0).model());
    }

    @Test
    void asksGroqWhenGeminiGivesNothing() {
        when(ipoService.listUsIpos(null, null)).thenReturn(List.of(usListing("ACME")));
        gemini.behaviour = prompt -> {
            throw new AiProviderException("Gemini is busy");
        };

        service.requestAnalysis(SectorMarket.US, "ACME", AiProviderChoice.AUTO);

        IpoAnalysesResponse after = service.getAnalyses(SectorMarket.US, "ACME");
        assertEquals(List.of(AiProvider.GROQ), after.analyses().stream().map(a -> a.provider()).toList());
        assertEquals("Gemini is busy", after.failures().get(0).message());
        assertEquals(List.of(), after.pending());
    }

    @Test
    void pausesAProviderThatSaidItIsRateLimited() {
        when(ipoService.listUsIpos(null, null)).thenReturn(List.of(usListing("ACME")));
        gemini.behaviour = prompt -> {
            throw AiProviderException.rateLimit("Gemini rate limit", Duration.ofMinutes(10), null);
        };
        service.requestAnalysis(SectorMarket.US, "ACME", AiProviderChoice.GEMINI);

        ResearchRejectedException exception = assertThrows(ResearchRejectedException.class,
                () -> service.requestAnalysis(SectorMarket.US, "ACME", AiProviderChoice.GEMINI));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, exception.getStatus());
        assertTrue(exception.getMessage().contains("10 minutes"));
    }

    @Test
    void refusesWhenTheChosenProviderHasNoKey() {
        service = build(new FakeClient(AiProvider.GEMINI, false), groq);

        ResearchRejectedException exception = assertThrows(ResearchRejectedException.class,
                () -> service.requestAnalysis(SectorMarket.US, "ACME", AiProviderChoice.GEMINI));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        verify(ipoService, never()).listUsIpos(any(), any());
    }

    @Test
    void refusesAFreshAnalysisAskedForAgainAtOnce() {
        when(ipoService.listUsIpos(null, null)).thenReturn(List.of(usListing("ACME")));
        service.requestAnalysis(SectorMarket.US, "ACME", AiProviderChoice.GEMINI);
        saved.get(0).setGeneratedAt(clock.instant());

        ResearchRejectedException exception = assertThrows(ResearchRejectedException.class,
                () -> service.requestAnalysis(SectorMarket.US, "ACME", AiProviderChoice.GEMINI));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, exception.getStatus());
        assertEquals(1, gemini.calls);
    }

    @Test
    void answersNotFoundForAnIpoThatIsNotInTheCalendarAndStartsNothing() {
        when(ipoService.listUsIpos(null, null)).thenReturn(List.of(usListing("ACME")));

        assertThrows(ResourceNotFoundException.class,
                () -> service.requestAnalysis(SectorMarket.US, "OTHER", AiProviderChoice.AUTO));

        verify(runner, never()).run(any(Runnable.class));
        assertEquals(List.of(), service.getAnalyses(SectorMarket.US, "OTHER").pending());
    }

    @Test
    void readingNeverCallsAProvider() {
        service.getAnalyses(SectorMarket.INDIA, "acme-ipo");

        verify(ipoService, never()).getIndiaIpoDetail(any());
        verify(callRepository, never()).save(any());
        assertEquals(0, gemini.calls + groq.calls);
        verify(repository).findByMarketAndIpoKey(eq(SectorMarket.INDIA), eq("acme-ipo"));
    }
}
