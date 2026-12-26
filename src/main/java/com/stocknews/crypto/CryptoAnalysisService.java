package com.stocknews.crypto;

import com.stocknews.ai.RawAnswers;
import com.stocknews.ai.AiApiCall;
import com.stocknews.ai.AiMetrics;
import com.stocknews.ai.AnalysisDrafts;
import com.stocknews.ai.AiApiCallRepository;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderChoice;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.ResearchProperties;
import com.stocknews.ai.ResearchTaskRunner;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.common.exception.ResearchRejectedException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.crypto.CryptoAnalysesResponse.Analysis;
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
 * Saved AI analyses of coins and groups of coins, and requests for new ones. Reading never calls a provider. A request
 * runs in the background on the same single worker as the sector analyses, so the providers' free limits are shared;
 * which requests are running or failed is kept in memory, so a restart forgets them.
 */
@Service
@Slf4j
public class CryptoAnalysisService {

    private record JobKey(String key, AiProvider provider) {
    }

    private final CryptoAnalysisRepository repository;
    private final AiApiCallRepository aiApiCallRepository;
    private final CryptoAnalysisPromptFactory promptFactory;
    private final CryptoAnalysisParser parser;
    private final ResearchTaskRunner researchTaskRunner;
    private final ResearchProperties researchProperties;
    private final ObjectMapper objectMapper;
    private final List<SectorAnalysisClient> clients;
    private final RawAnswers rawAnswers;
    private final Clock clock;
    private final Set<JobKey> pending = ConcurrentHashMap.newKeySet();
    private final AnalysisDrafts<JobKey, Analysis> drafts = new AnalysisDrafts<>();
    private final Map<JobKey, String> failures = new ConcurrentHashMap<>();
    private final Map<AiProvider, Instant> pausedUntil = new ConcurrentHashMap<>();

    @Autowired
    public CryptoAnalysisService(CryptoAnalysisRepository repository, AiApiCallRepository aiApiCallRepository,
            CryptoAnalysisPromptFactory promptFactory, CryptoAnalysisParser parser,
            ResearchTaskRunner researchTaskRunner, ResearchProperties researchProperties, ObjectMapper objectMapper,
            List<SectorAnalysisClient> clients,
            RawAnswers rawAnswers) {
        this(repository, aiApiCallRepository, promptFactory, parser, researchTaskRunner, researchProperties,
                objectMapper, clients, Clock.systemUTC(), rawAnswers);
    }

    CryptoAnalysisService(CryptoAnalysisRepository repository, AiApiCallRepository aiApiCallRepository,
            CryptoAnalysisPromptFactory promptFactory, CryptoAnalysisParser parser,
            ResearchTaskRunner researchTaskRunner, ResearchProperties researchProperties, ObjectMapper objectMapper,
            List<SectorAnalysisClient> clients, Clock clock,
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
        this.clock = clock;
    }

    public CryptoAnalysesResponse getAnalyses(CryptoSubjectKind kind, String name, String symbol) {
        return toResponse(kind, name, symbol);
    }

    /**
     * Starts writing a new analysis and returns at once. Does nothing when one of the chosen providers is already
     * writing this analysis.
     *
     * @throws ResearchRejectedException when no chosen provider may be called now
     */
    public synchronized CryptoAnalysesResponse requestAnalysis(CryptoAnalysisRequest request, AiProviderChoice choice) {
        CryptoSubjectKind kind = request.kind();
        String key = keyOf(kind, request.name(), request.symbol());
        boolean alreadyRunning = choice.providers().stream().anyMatch(provider -> pending.contains(new JobKey(key, provider)));
        if (alreadyRunning) {
            return toResponse(kind, request.name(), request.symbol());
        }
        List<AiProvider> candidates = new ArrayList<>();
        List<String> refusals = new ArrayList<>();
        HttpStatus refusalStatus = HttpStatus.SERVICE_UNAVAILABLE;
        for (AiProvider provider : choice.providers()) {
            if (!isConfigured(provider)) {
                refusals.add(nameOf(provider) + " is switched off or has no API key");
                continue;
            }
            Optional<String> limit = findLimit(new JobKey(key, provider));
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
        choice.providers().forEach(provider -> failures.remove(new JobKey(key, provider)));
        pending.add(new JobKey(key, candidates.get(0)));
        CryptoAnalysesResponse response = toResponse(kind, request.name(), request.symbol());
        CryptoAnalysisRequest copy = new CryptoAnalysisRequest(kind, request.name(), request.symbol(),
                List.copyOf(request.symbols()));
        researchTaskRunner.run(AiMetrics.job("crypto", () -> writeAnalysis(copy, key, candidates)));
        return response;
    }

    // ---- Background work ----

    /** Tries the providers in order until one gives an analysis. */
    private void writeAnalysis(CryptoAnalysisRequest request, String key, List<AiProvider> candidates) {
        for (int index = 0; index < candidates.size(); index++) {
            JobKey job = new JobKey(key, candidates.get(index));
            pending.add(job);
            boolean isSaved = false;
            try {
                Optional<String> limit = findLimit(job);
                if (limit.isPresent()) {
                    fail(job, limit.get());
                    continue;
                }
                callProvider(job, request);
                isSaved = true;
                // Another provider failing on the way is no news once there is an analysis.
                candidates.stream().filter(other -> other != job.provider())
                        .forEach(other -> failures.remove(new JobKey(key, other)));
                return;
            } catch (AiProviderException exception) {
                if (exception.isRateLimited()) {
                    pause(job.provider(), exception);
                }
                fail(job, exception.getMessage());
                log.warn("Crypto analysis failed: provider={} subject={} reason={}", job.provider(), key,
                        exception.getMessage());
            } catch (RuntimeException exception) {
                fail(job, "The analysis could not be saved");
                log.error("Crypto analysis failed: provider={} subject={} exceptionType={}", job.provider(), key,
                        exception.getClass().getSimpleName());
            } finally {
                // The next provider is marked first, so a reader never sees a gap between the two.
                if (!isSaved && index + 1 < candidates.size()) {
                    pending.add(new JobKey(key, candidates.get(index + 1)));
                }
                drafts.remove(job);
                pending.remove(job);
            }
        }
    }

    private void callProvider(JobKey job, CryptoAnalysisRequest request) {
        SectorAnalysisClient client = findClient(job.provider()).orElseThrow();
        aiApiCallRepository.save(new AiApiCall(job.provider(), clock.instant()));
        SectorAnalysisAnswer answer = client.fetchAnalysis(promptFactory.createPrompt(
                request.kind(), request.name(), request.symbol(), request.symbols())
                .watchedBy(drafts.listener(job, json ->
                        new Analysis(job.provider(), AnalysisDrafts.WRITING, null, parser.parse(json)))));
        CryptoAnalysisContent content = parser.parse(answer.json());
        CryptoAnalysis saved = repository.findBySubjectKeyAndProvider(job.key(), job.provider())
                .orElseGet(CryptoAnalysis::new);
        saved.setSubjectKey(job.key());
        saved.setSubjectName(request.name());
        saved.setProvider(job.provider());
        saved.setModel(answer.model());
        saved.setContent(toJson(content));
        Instant writtenAt = RawAnswers.exact(clock.instant());
        saved.setGeneratedAt(writtenAt);
        repository.save(saved);
        repository.deleteBySubjectKeyAndProviderNot(job.key(), job.provider());
        rawAnswers.keep("crypto", job.key(), job.provider(), writtenAt,
                List.of(new RawAnswers.Part("ANSWER", answer.model(), answer.json())));
        log.info("Saved crypto analysis: provider={} model={} subject={}", job.provider(), answer.model(), job.key());
    }

    private void fail(JobKey job, String reason) {
        boolean hasSaved = repository.findBySubjectKeyAndProvider(job.key(), job.provider()).isPresent();
        failures.put(job, hasSaved ? reason + ". The saved analysis is unchanged" : reason);
    }

    private void pause(AiProvider provider, AiProviderException exception) {
        Duration wait = exception.getRetryAfter().orElse(Duration.ofMinutes(researchProperties.getPauseMinutes()));
        pausedUntil.put(provider, clock.instant().plus(wait));
        log.warn("AI provider paused: provider={} seconds={}", provider, wait.toSeconds());
    }

    // ---- Limits ----

    /** Why the provider must not be called for this subject now; empty when it may. */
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
        boolean justFetched = repository.findBySubjectKeyAndProvider(job.key(), job.provider())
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

    /** "coin:" and the upper-case ticker, or "group:" and the name in lower case with single spaces. */
    static String keyOf(CryptoSubjectKind kind, String name, String symbol) {
        if (kind == CryptoSubjectKind.COIN) {
            String ticker = symbol == null || symbol.isBlank() ? name : symbol;
            return "coin:" + ticker.trim().toUpperCase(Locale.ROOT);
        }
        return "group:" + name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private CryptoAnalysesResponse toResponse(CryptoSubjectKind kind, String name, String symbol) {
        String key = keyOf(kind, name, symbol);
        // Running requests are read first: one that finishes in between then shows as running, not as missing.
        List<AiProvider> running = Arrays.stream(AiProvider.values())
                .filter(provider -> pending.contains(new JobKey(key, provider)))
                .toList();
        List<Analysis> saved = repository.findBySubjectKey(key).stream()
                .sorted((first, second) -> first.getProvider().compareTo(second.getProvider()))
                .map(this::readAnalysis)
                .flatMap(Optional::stream)
                .toList();
        List<Analysis> analyses = drafts.over(saved, provider -> new JobKey(key, provider), Analysis::provider);
        List<Failure> failed = Arrays.stream(AiProvider.values())
                .flatMap(provider -> Optional.ofNullable(failures.get(new JobKey(key, provider)))
                        .map(message -> new Failure(provider, message))
                        .stream())
                .toList();
        List<ProviderStatus> providers = Arrays.stream(AiProvider.values())
                .map(provider -> new ProviderStatus(provider, isConfigured(provider)))
                .toList();
        return new CryptoAnalysesResponse(kind, name, symbol, analyses, running, failed, providers);
    }

    /** Empty for a saved row that can no longer be read, so it can be fetched again. */
    private Optional<Analysis> readAnalysis(CryptoAnalysis analysis) {
        try {
            return Optional.of(new Analysis(analysis.getProvider(), analysis.getModel(), analysis.getGeneratedAt(),
                    parser.parse(analysis.getContent())));
        } catch (AiProviderException exception) {
            log.warn("Unreadable saved crypto analysis: provider={} analysisId={}", analysis.getProvider(),
                    analysis.getId());
            return Optional.empty();
        }
    }

    private String toJson(CryptoAnalysisContent content) {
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
