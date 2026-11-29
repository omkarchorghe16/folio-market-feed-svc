package com.stocknews.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPart;
import com.stocknews.ai.SectorAnalysisPromptFactory;
import com.stocknews.config.ResearchProperties;
import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.SectorAnalysesResponse;
import com.stocknews.dto.SectorAnalysesResponse.Analysis;
import com.stocknews.dto.SectorAnalysesResponse.Failure;
import com.stocknews.dto.SectorAnalysesResponse.ProviderStatus;
import com.stocknews.dto.SectorAnalysisContent;
import com.stocknews.dto.SectorCompetition;
import com.stocknews.dto.SectorOutlook;
import com.stocknews.exception.ResearchRejectedException;
import com.stocknews.exception.ResourceNotFoundException;
import com.stocknews.model.AiApiCall;
import com.stocknews.model.AiProvider;
import com.stocknews.model.ResearchSector;
import com.stocknews.model.SectorAnalysis;
import com.stocknews.model.SectorMarket;
import com.stocknews.repository.AiApiCallRepository;
import com.stocknews.research.ResearchStore;
import com.stocknews.research.ResearchTaskRunner;
import com.stocknews.research.SectorAnalysisParser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Saved sector analyses and requests for new ones. Reading never calls a provider. A request runs in the background;
 * which requests are running or failed is kept in memory, so a restart forgets them.
 */
@Service
@Slf4j
public class SectorAnalysisService {

    private record JobKey(SectorMarket market, Integer sectorId, AiProvider provider) {
    }

    /** What an analysis is about, copied so the background work needs no entity. */
    private record SectorSubject(SectorMarket market, Integer sectorId, String name, String description) {
    }

    private final ResearchStore researchStore;
    private final ResearchTaskRunner researchTaskRunner;
    private final SectorAnalysisPromptFactory sectorAnalysisPromptFactory;
    private final SectorAnalysisParser sectorAnalysisParser;
    private final AiApiCallRepository aiApiCallRepository;
    private final ResearchProperties researchProperties;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final List<SectorAnalysisClient> clients;
    private final Set<JobKey> pending = ConcurrentHashMap.newKeySet();
    private final Map<JobKey, String> failures = new ConcurrentHashMap<>();
    private final Map<AiProvider, Instant> pausedUntil = new ConcurrentHashMap<>();

    @Autowired
    public SectorAnalysisService(ResearchStore researchStore, ResearchTaskRunner researchTaskRunner,
            SectorAnalysisPromptFactory sectorAnalysisPromptFactory, SectorAnalysisParser sectorAnalysisParser,
            AiApiCallRepository aiApiCallRepository, ResearchProperties researchProperties, ObjectMapper objectMapper,
            List<SectorAnalysisClient> clients) {
        this(researchStore, researchTaskRunner, sectorAnalysisPromptFactory, sectorAnalysisParser,
                aiApiCallRepository, researchProperties, objectMapper, clients, Clock.systemUTC());
    }

    SectorAnalysisService(ResearchStore researchStore, ResearchTaskRunner researchTaskRunner,
            SectorAnalysisPromptFactory sectorAnalysisPromptFactory, SectorAnalysisParser sectorAnalysisParser,
            AiApiCallRepository aiApiCallRepository, ResearchProperties researchProperties, ObjectMapper objectMapper,
            List<SectorAnalysisClient> clients, Clock clock) {
        this.researchStore = researchStore;
        this.researchTaskRunner = researchTaskRunner;
        this.sectorAnalysisPromptFactory = sectorAnalysisPromptFactory;
        this.sectorAnalysisParser = sectorAnalysisParser;
        this.aiApiCallRepository = aiApiCallRepository;
        this.researchProperties = researchProperties;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.clients = List.copyOf(clients);
    }

    public SectorAnalysesResponse getAnalyses(Integer sectorId, SectorMarket market) {
        return toResponse(findSector(sectorId, market), market);
    }

    /**
     * Starts writing a new analysis and returns at once. Does nothing when one of the chosen providers is already
     * writing this sector's analysis.
     *
     * @throws ResearchRejectedException when no chosen provider may be called now
     */
    public synchronized SectorAnalysesResponse requestAnalysis(Integer sectorId, SectorMarket market,
            AiProviderChoice choice) {
        ResearchSector sector = findSector(sectorId, market);
        boolean alreadyRunning = choice.providers().stream()
                .anyMatch(provider -> pending.contains(new JobKey(market, sectorId, provider)));
        if (alreadyRunning) {
            return toResponse(sector, market);
        }
        List<AiProvider> candidates = new ArrayList<>();
        List<String> refusals = new ArrayList<>();
        HttpStatus refusalStatus = HttpStatus.SERVICE_UNAVAILABLE;
        for (AiProvider provider : choice.providers()) {
            if (!isConfigured(provider)) {
                refusals.add(nameOf(provider) + " has no API key");
                continue;
            }
            Optional<String> limit = findLimit(new JobKey(market, sectorId, provider));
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
        choice.providers().forEach(provider -> failures.remove(new JobKey(market, sectorId, provider)));
        JobKey first = new JobKey(market, sectorId, candidates.get(0));
        pending.add(first);
        // Read before starting, so the answer shows the request as running.
        SectorAnalysesResponse response = toResponse(sector, market);
        SectorSubject subject = new SectorSubject(market, sectorId, sector.getName(), sector.getDescription());
        researchTaskRunner.run(() -> writeAnalysis(subject, candidates));
        return response;
    }

    // ---- Background work ----

    /** Tries the providers in order until one gives an analysis. */
    private void writeAnalysis(SectorSubject subject, List<AiProvider> candidates) {
        for (int index = 0; index < candidates.size(); index++) {
            JobKey job = new JobKey(subject.market(), subject.sectorId(), candidates.get(index));
            pending.add(job);
            boolean isSaved = false;
            try {
                // A limit may have started while the request was waiting its turn.
                Optional<String> limit = findLimit(job);
                if (limit.isPresent()) {
                    fail(job, limit.get());
                    continue;
                }
                callProvider(job, subject);
                isSaved = true;
                return;
            } catch (AiProviderException exception) {
                if (exception.isRateLimited()) {
                    pause(job.provider(), exception);
                }
                fail(job, exception.getMessage());
                log.warn("Sector analysis failed: provider={} market={} sectorId={} reason={}", job.provider(),
                        job.market(), job.sectorId(), exception.getMessage());
            } catch (RuntimeException exception) {
                fail(job, "The analysis could not be saved");
                log.error("Sector analysis failed: provider={} market={} sectorId={} exceptionType={}",
                        job.provider(), job.market(), job.sectorId(), exception.getClass().getSimpleName());
            } finally {
                // The next provider is marked first, so a reader never sees a gap between the two.
                if (!isSaved && index + 1 < candidates.size()) {
                    pending.add(new JobKey(job.market(), job.sectorId(), candidates.get(index + 1)));
                }
                pending.remove(job);
            }
        }
    }

    /**
     * Asks for each part of the provider and saves them as one analysis. Without the core part nothing is saved.
     * When an extra part is missing, a saved analysis that has extra sections is kept; otherwise what was written
     * is saved and the gap reported.
     */
    private void callProvider(JobKey job, SectorSubject subject) {
        SectorAnalysisClient client = findClient(job.provider()).orElseThrow();
        Set<String> models = new LinkedHashSet<>();
        SectorAnalysisContent content = null;
        SectorCompetition competition = null;
        SectorOutlook outlook = null;
        String gap = null;
        for (SectorAnalysisPart part : client.parts()) {
            try {
                if (part != SectorAnalysisPart.CORE) {
                    Optional<String> limit = findQuotaLimit(job.provider());
                    if (limit.isPresent()) {
                        gap = limit.get();
                        break;
                    }
                }
                aiApiCallRepository.save(new AiApiCall(job.provider(), clock.instant()));
                SectorAnalysisAnswer answer = client.fetchAnalysis(sectorAnalysisPromptFactory.createPrompt(
                        subject.market(), subject.name(), subject.description(), part));
                switch (part) {
                    case CORE -> content = sectorAnalysisParser.parse(answer.json());
                    case COMPETITION -> competition = sectorAnalysisParser.parseCompetition(answer.json());
                    case OUTLOOK -> outlook = sectorAnalysisParser.parseOutlook(answer.json());
                }
                models.add(answer.model());
            } catch (AiProviderException exception) {
                if (part == SectorAnalysisPart.CORE) {
                    throw exception;
                }
                gap = exception.getMessage();
                log.warn("Sector analysis part failed: provider={} part={} sectorId={} reason={}", job.provider(),
                        part, job.sectorId(), gap);
                if (exception.isRateLimited()) {
                    pause(job.provider(), exception);
                    break;
                }
            }
        }
        if (content == null) {
            throw new AiProviderException(nameOf(job.provider()) + " returned no analysis");
        }
        if (gap != null && hasSavedExtraSections(job)) {
            throw new AiProviderException("Some sections could not be written: " + gap);
        }
        researchStore.saveAnalysis(job.market(), job.sectorId(), job.provider(), String.join(", ", models),
                toJson(content.withExtraSections(competition, outlook)), clock.instant());
        if (gap != null) {
            failures.put(job, "Saved without some sections: " + gap);
        }
        log.info("Saved sector analysis: provider={} models={} market={} sectorId={} complete={}", job.provider(),
                models, job.market(), job.sectorId(), gap == null);
    }

    private boolean hasSavedExtraSections(JobKey job) {
        return researchStore.findAnalyses(job.market(), job.sectorId()).stream()
                .filter(analysis -> analysis.getProvider() == job.provider())
                .map(this::toAnalysis)
                .flatMap(Optional::stream)
                .anyMatch(analysis -> analysis.content().competition() != null
                        || analysis.content().outlook() != null);
    }

    private void fail(JobKey job, String reason) {
        boolean hasSaved = researchStore.findAnalyses(job.market(), job.sectorId()).stream()
                .anyMatch(analysis -> analysis.getProvider() == job.provider());
        failures.put(job, hasSaved ? reason + ". The saved analysis is unchanged" : reason);
    }

    private void pause(AiProvider provider, AiProviderException exception) {
        Duration wait = exception.getRetryAfter()
                .orElse(Duration.ofMinutes(researchProperties.getPauseMinutes()));
        pausedUntil.put(provider, clock.instant().plus(wait));
        log.warn("AI provider paused: provider={} seconds={}", provider, wait.toSeconds());
    }

    // ---- Limits ----

    /** Why the provider must not be called for this sector now; empty when it may. */
    private Optional<String> findLimit(JobKey job) {
        Optional<String> quotaLimit = findQuotaLimit(job.provider());
        if (quotaLimit.isPresent()) {
            return quotaLimit;
        }
        Instant now = clock.instant();
        Instant cooldownStart = now.minusSeconds(researchProperties.getCooldownSeconds());
        boolean justFetched = researchStore.findAnalyses(job.market(), job.sectorId()).stream()
                .anyMatch(analysis -> analysis.getProvider() == job.provider()
                        && analysis.getGeneratedAt().isAfter(cooldownStart));
        return justFetched
                ? Optional.of(nameOf(job.provider()) + " analysis was just fetched; wait a moment")
                : Optional.empty();
    }

    /** A pause or the daily limit, which apply to every sector. */
    private Optional<String> findQuotaLimit(AiProvider provider) {
        Instant now = clock.instant();
        Instant pauseEnd = pausedUntil.get(provider);
        if (pauseEnd != null && pauseEnd.isAfter(now)) {
            return Optional.of(nameOf(provider) + " reached its free limit; try again in "
                    + describe(Duration.between(now, pauseEnd)));
        }
        long calls = aiApiCallRepository.countByProviderAndCalledAtAfter(provider, now.minus(Duration.ofDays(1)));
        return calls >= researchProperties.getDailyCallLimit()
                ? Optional.of(nameOf(provider) + " reached this app's limit of "
                        + researchProperties.getDailyCallLimit() + " requests in 24 hours")
                : Optional.empty();
    }

    private boolean isConfigured(AiProvider provider) {
        return findClient(provider).map(SectorAnalysisClient::isConfigured).orElse(false);
    }

    private Optional<SectorAnalysisClient> findClient(AiProvider provider) {
        return clients.stream().filter(client -> client.provider() == provider).findFirst();
    }

    // ---- Mapping ----

    private ResearchSector findSector(Integer sectorId, SectorMarket market) {
        return researchStore.findSector(market, sectorId)
                .orElseThrow(() -> new ResourceNotFoundException("Sector not found: " + sectorId));
    }

    private SectorAnalysesResponse toResponse(ResearchSector sector, SectorMarket market) {
        // Running requests are read first: one that finishes in between then shows as running, not as missing.
        List<AiProvider> running = Arrays.stream(AiProvider.values())
                .filter(provider -> pending.contains(new JobKey(market, sector.getId(), provider)))
                .toList();
        List<Analysis> analyses = researchStore.findAnalyses(market, sector.getId()).stream()
                .sorted((first, second) -> first.getProvider().compareTo(second.getProvider()))
                .map(this::toAnalysis)
                .flatMap(Optional::stream)
                .toList();
        List<Failure> failed = Arrays.stream(AiProvider.values())
                .flatMap(provider -> Optional
                        .ofNullable(failures.get(new JobKey(market, sector.getId(), provider)))
                        .map(message -> new Failure(provider, message))
                        .stream())
                .toList();
        List<ProviderStatus> providers = Arrays.stream(AiProvider.values())
                .map(provider -> new ProviderStatus(provider, isConfigured(provider)))
                .toList();
        return new SectorAnalysesResponse(sector.getId(), sector.getName(), sector.getDescription(), market,
                analyses, running, failed, providers);
    }

    /** Empty for a saved row that can no longer be read, so it can be fetched again. */
    private Optional<Analysis> toAnalysis(SectorAnalysis analysis) {
        try {
            return Optional.of(new Analysis(analysis.getProvider(), analysis.getModel(), analysis.getGeneratedAt(),
                    sectorAnalysisParser.parse(analysis.getContent())));
        } catch (AiProviderException exception) {
            log.warn("Unreadable saved sector analysis: provider={} sectorId={}", analysis.getProvider(),
                    analysis.getSectorId());
            return Optional.empty();
        }
    }

    private String toJson(SectorAnalysisContent content) {
        try {
            return objectMapper.writeValueAsString(content);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot write the analysis as JSON", exception);
        }
    }

    private static String nameOf(AiProvider provider) {
        return provider == AiProvider.GEMINI ? "Gemini" : "Groq";
    }

    private static String describe(Duration wait) {
        return wait.toSeconds() < 120 ? Math.max(wait.toSeconds(), 1) + " seconds" : wait.toMinutes() + " minutes";
    }
}
