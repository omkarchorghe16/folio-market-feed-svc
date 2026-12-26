package com.stocknews.etf;

import com.stocknews.ai.RawAnswers;
import com.stocknews.ai.AiApiCall;
import com.stocknews.ai.AiMetrics;
import com.stocknews.ai.AnalysisDrafts;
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
import com.stocknews.common.exception.ResearchRejectedException;
import com.stocknews.common.model.SectorMarket;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.etf.EtfAnalysesResponse.Analysis;
import com.stocknews.research.SectorAnalysesResponse.Failure;
import com.stocknews.research.SectorAnalysesResponse.ProviderStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Saved AI analyses of single ETFs, and requests for new ones. Reading never calls a provider. A request runs in the
 * background on the same single worker as the sector analyses, so the providers' free limits are shared; which
 * requests are running or failed is kept in memory, so a restart forgets them.
 */
@Service
@Slf4j
public class EtfAnalysisService {

    private record JobKey(SectorMarket market, String symbol, AiProvider provider) {
    }

    private final EtfAnalysisRepository repository;
    private final AiApiCallRepository aiApiCallRepository;
    private final EtfAnalysisPromptFactory promptFactory;
    private final EtfAnalysisParser parser;
    private final ResearchTaskRunner researchTaskRunner;
    private final ResearchProperties researchProperties;
    private final ObjectMapper objectMapper;
    private final List<SectorAnalysisClient> clients;
    private final RawAnswers rawAnswers;
    private final AnalysisNewsClient newsClient;
    private final Clock clock;
    private final Set<JobKey> pending = ConcurrentHashMap.newKeySet();
    private final AnalysisDrafts<JobKey, Analysis> drafts = new AnalysisDrafts<>();
    private final Map<JobKey, String> failures = new ConcurrentHashMap<>();
    private final Map<AiProvider, Instant> pausedUntil = new ConcurrentHashMap<>();

    @Autowired
    public EtfAnalysisService(EtfAnalysisRepository repository, AiApiCallRepository aiApiCallRepository,
            EtfAnalysisPromptFactory promptFactory, EtfAnalysisParser parser, ResearchTaskRunner researchTaskRunner,
            ResearchProperties researchProperties, ObjectMapper objectMapper, List<SectorAnalysisClient> clients,
            AnalysisNewsClient newsClient,
            RawAnswers rawAnswers) {
        this(repository, aiApiCallRepository, promptFactory, parser, researchTaskRunner, researchProperties,
                objectMapper, clients, newsClient, Clock.systemUTC(), rawAnswers);
    }

    EtfAnalysisService(EtfAnalysisRepository repository, AiApiCallRepository aiApiCallRepository,
            EtfAnalysisPromptFactory promptFactory, EtfAnalysisParser parser, ResearchTaskRunner researchTaskRunner,
            ResearchProperties researchProperties, ObjectMapper objectMapper, List<SectorAnalysisClient> clients,
            AnalysisNewsClient newsClient, Clock clock,
            RawAnswers rawAnswers) {
        this.rawAnswers = rawAnswers;
        this.repository = repository;
        this.aiApiCallRepository = aiApiCallRepository;
        this.promptFactory = promptFactory;
        this.parser = parser;
        this.researchTaskRunner = researchTaskRunner;
        this.researchProperties = researchProperties;
        this.objectMapper = objectMapper;
        this.clients = List.copyOf(clients);
        this.newsClient = newsClient;
        this.clock = clock;
    }

    public EtfAnalysesResponse getAnalyses(SectorMarket market, String symbol) {
        return toResponse(market, normalize(symbol));
    }

    /**
     * Starts writing a new analysis and returns at once. Does nothing when one of the chosen providers is already
     * writing this analysis.
     *
     * @throws ResearchRejectedException when no chosen provider may be called now
     */
    public synchronized EtfAnalysesResponse requestAnalysis(SectorMarket market, EtfAnalysisRequest request,
            AiProviderChoice choice) {
        String symbol = normalize(request.symbol());
        boolean alreadyRunning = choice.providers().stream()
                .anyMatch(provider -> pending.contains(new JobKey(market, symbol, provider)));
        if (alreadyRunning) {
            return toResponse(market, symbol);
        }
        List<AiProvider> candidates = new ArrayList<>();
        List<String> refusals = new ArrayList<>();
        HttpStatus refusalStatus = HttpStatus.SERVICE_UNAVAILABLE;
        for (AiProvider provider : choice.providers()) {
            if (!isConfigured(provider)) {
                refusals.add(nameOf(provider) + " is switched off or has no API key");
                continue;
            }
            Optional<String> limit = findLimit(new JobKey(market, symbol, provider));
            if (limit.isPresent()) {
                refusals.add(limit.get());
                refusalStatus = HttpStatus.TOO_MANY_REQUESTS;
            } else {
                candidates.add(provider);
            }
        }
        if (candidates.isEmpty()) {
            throw new ResearchRejectedException(refusalStatus, String.join(". ", refusals) + ".");
        }
        choice.providers().forEach(provider -> failures.remove(new JobKey(market, symbol, provider)));
        pending.add(new JobKey(market, symbol, candidates.get(0)));
        EtfAnalysesResponse response = toResponse(market, symbol);
        String name = request.name() == null ? "" : request.name().trim();
        List<String> types = List.copyOf(request.types());
        researchTaskRunner.run(AiMetrics.job("etf", () -> writeAnalysis(market, symbol, name, types, candidates)));
        return response;
    }

    // ---- Background work ----

    /** Tries the providers in order until one gives an analysis. */
    private void writeAnalysis(SectorMarket market, String symbol, String name, List<String> types,
            List<AiProvider> candidates) {
        for (int index = 0; index < candidates.size(); index++) {
            JobKey job = new JobKey(market, symbol, candidates.get(index));
            pending.add(job);
            boolean isSaved = false;
            try {
                Optional<String> limit = findLimit(job);
                if (limit.isPresent()) {
                    fail(job, limit.get());
                    continue;
                }
                callProvider(job, name, types);
                isSaved = true;
                // Another provider failing on the way is no news once there is an analysis.
                candidates.stream().filter(other -> other != job.provider())
                        .forEach(other -> failures.remove(new JobKey(market, symbol, other)));
                return;
            } catch (AiProviderException exception) {
                if (exception.isRateLimited()) {
                    pause(job.provider(), exception);
                }
                fail(job, exception.getMessage());
                log.warn("ETF analysis failed: provider={} market={} symbol={} reason={}", job.provider(), market,
                        symbol, exception.getMessage());
            } catch (RuntimeException exception) {
                fail(job, "The analysis could not be saved");
                log.error("ETF analysis failed: provider={} market={} symbol={} exceptionType={}", job.provider(),
                        market, symbol, exception.getClass().getSimpleName());
            } finally {
                // The next provider is marked first, so a reader never sees a gap between the two.
                if (!isSaved && index + 1 < candidates.size()) {
                    pending.add(new JobKey(market, symbol, candidates.get(index + 1)));
                }
                drafts.remove(job);
                pending.remove(job);
            }
        }
    }

    private void callProvider(JobKey job, String name, List<String> types) {
        SectorAnalysisClient client = findClient(job.provider()).orElseThrow();
        aiApiCallRepository.save(new AiApiCall(job.provider(), clock.instant()));
        List<AnalysisNewsItem> news = newsClient.search(job.symbol(), name, job.market() == SectorMarket.INDIA);
        SectorAnalysisAnswer answer = client.fetchAnalysis(promptFactory.createPrompt(job.market(), job.symbol(), name, types,
                        client.hasRoomForExtraSections(), news)
                .watchedBy(drafts.listener(job, json ->
                        new Analysis(job.provider(), AnalysisDrafts.WRITING, null, parser.parse(json)))));
        EtfAnalysisContent content = parser.parse(answer.json()).withNews(news);
        EtfAnalysis saved = repository.findByMarketAndSymbolAndProvider(job.market(), job.symbol(), job.provider())
                .orElseGet(EtfAnalysis::new);
        saved.setMarket(job.market());
        saved.setSymbol(job.symbol());
        saved.setEtfName(name.isEmpty() ? null : name);
        saved.setProvider(job.provider());
        saved.setModel(answer.model());
        saved.setContent(toJson(content));
        Instant writtenAt = RawAnswers.exact(clock.instant());
        saved.setGeneratedAt(writtenAt);
        repository.save(saved);
        repository.deleteByMarketAndSymbolAndProviderNot(job.market(), job.symbol(), job.provider());
        rawAnswers.keep("etf", job.market() + ":" + job.symbol(), job.provider(), writtenAt,
                List.of(new RawAnswers.Part("ANSWER", answer.model(), answer.json())));
        log.info("Saved ETF analysis: provider={} model={} market={} symbol={}", job.provider(), answer.model(),
                job.market(), job.symbol());
    }

    private void fail(JobKey job, String reason) {
        boolean hasSaved = repository.findByMarketAndSymbolAndProvider(job.market(), job.symbol(), job.provider())
                .isPresent();
        failures.put(job, hasSaved ? reason + ". The saved analysis is unchanged" : reason);
    }

    private void pause(AiProvider provider, AiProviderException exception) {
        Duration wait = exception.getRetryAfter().orElse(Duration.ofMinutes(researchProperties.getPauseMinutes()));
        pausedUntil.put(provider, clock.instant().plus(wait));
        log.warn("AI provider paused: provider={} seconds={}", provider, wait.toSeconds());
    }

    // ---- Limits ----

    /** Why the provider must not be called for this ETF now; empty when it may. */
    private Optional<String> findLimit(JobKey job) {
        Instant now = clock.instant();
        Instant pauseEnd = pausedUntil.get(job.provider());
        if (pauseEnd != null && pauseEnd.isAfter(now)) {
            return Optional.of(nameOf(job.provider()) + " reached its free limit; try again in "
                    + describe(Duration.between(now, pauseEnd)));
        }
        long calls = aiApiCallRepository.countByProviderAndCalledAtAfter(job.provider(), now.minus(Duration.ofDays(1)));
        if (calls >= researchProperties.getDailyCallLimit()) {
            return Optional.of(nameOf(job.provider()) + " reached this app's limit of "
                    + researchProperties.getDailyCallLimit() + " requests in 24 hours");
        }
        Instant cooldownStart = now.minusSeconds(researchProperties.getCooldownSeconds());
        boolean justFetched = repository.findByMarketAndSymbolAndProvider(job.market(), job.symbol(), job.provider())
                .map(analysis -> analysis.getGeneratedAt().isAfter(cooldownStart))
                .orElse(false);
        return justFetched
                ? Optional.of(nameOf(job.provider()) + " analysis was just fetched; wait a moment")
                : Optional.empty();
    }

    private boolean isConfigured(AiProvider provider) {
        return findClient(provider).map(SectorAnalysisClient::isConfigured).orElse(false);
    }

    private Optional<SectorAnalysisClient> findClient(AiProvider provider) {
        return clients.stream().filter(client -> client.provider() == provider).findFirst();
    }

    // ---- Mapping ----

    static String normalize(String symbol) {
        return symbol.trim().toUpperCase(Locale.ROOT);
    }

    private EtfAnalysesResponse toResponse(SectorMarket market, String symbol) {
        // Running requests are read first: one that finishes in between then shows as running, not as missing.
        List<AiProvider> running = Arrays.stream(AiProvider.values())
                .filter(provider -> pending.contains(new JobKey(market, symbol, provider)))
                .toList();
        List<Analysis> saved = repository.findByMarketAndSymbol(market, symbol).stream()
                .sorted((first, second) -> first.getProvider().compareTo(second.getProvider()))
                .map(this::readAnalysis)
                .flatMap(Optional::stream)
                .toList();
        List<Analysis> analyses = drafts.over(saved, provider -> new JobKey(market, symbol, provider), Analysis::provider);
        List<Failure> failed = Arrays.stream(AiProvider.values())
                .flatMap(provider -> Optional.ofNullable(failures.get(new JobKey(market, symbol, provider)))
                        .map(message -> new Failure(provider, message))
                        .stream())
                .toList();
        List<ProviderStatus> providers = Arrays.stream(AiProvider.values())
                .map(provider -> new ProviderStatus(provider, isConfigured(provider)))
                .toList();
        return new EtfAnalysesResponse(market.name(), symbol, analyses, running, failed, providers);
    }

    /** Empty for a saved row that can no longer be read, so it can be fetched again. */
    private Optional<Analysis> readAnalysis(EtfAnalysis analysis) {
        try {
            return Optional.of(new Analysis(analysis.getProvider(), analysis.getModel(), analysis.getGeneratedAt(),
                    parser.parse(analysis.getContent())));
        } catch (AiProviderException exception) {
            log.warn("Unreadable saved ETF analysis: provider={} analysisId={}", analysis.getProvider(),
                    analysis.getId());
            return Optional.empty();
        }
    }

    private String toJson(EtfAnalysisContent content) {
        try {
            return objectMapper.writeValueAsString(content);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot write the analysis as JSON", exception);
        }
    }

    private static String nameOf(AiProvider provider) {
        return provider.displayName();
    }

    private static String describe(Duration wait) {
        return wait.toSeconds() < 120 ? Math.max(wait.toSeconds(), 1) + " seconds" : wait.toMinutes() + " minutes";
    }
}
