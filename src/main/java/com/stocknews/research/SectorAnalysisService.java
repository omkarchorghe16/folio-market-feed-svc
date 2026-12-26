package com.stocknews.research;

import com.stocknews.ai.RawAnswers;
import com.stocknews.ai.StockRow;
import com.stocknews.ai.AiApiCall;
import com.stocknews.ai.AiMetrics;
import com.stocknews.ai.AnalysisDrafts;
import com.stocknews.ai.AiApiCallRepository;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderChoice;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.AnalysisNewsItem;
import com.stocknews.ai.news.AnalysisNewsClient;
import com.stocknews.ai.AnalysisSubject;
import com.stocknews.ai.ResearchProperties;
import com.stocknews.ai.ResearchTaskRunner;
import com.stocknews.ai.SavedAnalysis;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPart;
import com.stocknews.ai.SectorAnalysisPromptFactory;
import com.stocknews.common.exception.ResearchRejectedException;
import com.stocknews.common.exception.ResourceNotFoundException;
import com.stocknews.common.model.SectorMarket;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.research.SectorAnalysesResponse.Analysis;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Saved analyses of sectors and their industries, and requests for new ones. Reading never calls a provider. A request runs in the background;
 * which requests are running or failed is kept in memory, so a restart forgets them.
 */
@Service
@Slf4j
public class SectorAnalysisService {

    private record JobKey(AnalysisTarget target, AiProvider provider) {
    }

    /** A target with its names, copied so the background work needs no entity. */
    private record Found(AnalysisTarget target, AnalysisSubject subject) {
    }

    private final ResearchStore researchStore;
    private final ResearchTaskRunner researchTaskRunner;
    private final SectorAnalysisPromptFactory sectorAnalysisPromptFactory;
    private final SectorAnalysisParser sectorAnalysisParser;
    private final AiApiCallRepository aiApiCallRepository;
    private final ResearchProperties researchProperties;
    private final ObjectMapper objectMapper;
    private final AnalysisNewsClient newsClient;
    private final Clock clock;
    private final List<SectorAnalysisClient> clients;
    private final RawAnswers rawAnswers;
    private final TickerChecker tickerChecker;
    private final Set<JobKey> pending = ConcurrentHashMap.newKeySet();
    private final AnalysisDrafts<JobKey, Analysis> drafts = new AnalysisDrafts<>();
    private final Map<JobKey, String> failures = new ConcurrentHashMap<>();
    private final Map<AiProvider, Instant> pausedUntil = new ConcurrentHashMap<>();

    @Autowired
    public SectorAnalysisService(ResearchStore researchStore, ResearchTaskRunner researchTaskRunner,
            SectorAnalysisPromptFactory sectorAnalysisPromptFactory, SectorAnalysisParser sectorAnalysisParser,
            AiApiCallRepository aiApiCallRepository, ResearchProperties researchProperties, ObjectMapper objectMapper,
            List<SectorAnalysisClient> clients, TickerChecker tickerChecker, AnalysisNewsClient newsClient,
            RawAnswers rawAnswers) {
        this(researchStore, researchTaskRunner, sectorAnalysisPromptFactory, sectorAnalysisParser,
                aiApiCallRepository, researchProperties, objectMapper, clients, tickerChecker, newsClient,
                Clock.systemUTC(), rawAnswers);
    }

    SectorAnalysisService(ResearchStore researchStore, ResearchTaskRunner researchTaskRunner,
            SectorAnalysisPromptFactory sectorAnalysisPromptFactory, SectorAnalysisParser sectorAnalysisParser,
            AiApiCallRepository aiApiCallRepository, ResearchProperties researchProperties, ObjectMapper objectMapper,
            List<SectorAnalysisClient> clients, TickerChecker tickerChecker, AnalysisNewsClient newsClient, Clock clock,
            RawAnswers rawAnswers) {
        this.rawAnswers = rawAnswers;
        this.researchStore = researchStore;
        this.researchTaskRunner = researchTaskRunner;
        this.sectorAnalysisPromptFactory = sectorAnalysisPromptFactory;
        this.sectorAnalysisParser = sectorAnalysisParser;
        this.aiApiCallRepository = aiApiCallRepository;
        this.researchProperties = researchProperties;
        this.objectMapper = objectMapper;
        this.newsClient = newsClient;
        this.clock = clock;
        this.clients = List.copyOf(clients);
        this.tickerChecker = tickerChecker;
    }

    public SectorAnalysesResponse getAnalyses(Integer sectorId, SectorMarket market) {
        return toResponse(findTarget(AnalysisTarget.ofSector(market, sectorId)));
    }

    public SectorAnalysesResponse getIndustryAnalyses(Integer sectorId, Integer industryId, SectorMarket market) {
        return toResponse(findTarget(new AnalysisTarget(market, sectorId, industryId)));
    }

    /**
     * Starts writing a new analysis and returns at once. Does nothing when one of the chosen providers is already
     * writing this analysis.
     *
     * @throws ResearchRejectedException when no chosen provider may be called now
     */
    public synchronized SectorAnalysesResponse requestAnalysis(Integer sectorId, SectorMarket market,
            AiProviderChoice choice) {
        return requestAnalysis(AnalysisTarget.ofSector(market, sectorId), choice);
    }

    /** As {@link #requestAnalysis(Integer, SectorMarket, AiProviderChoice)}, for one industry. */
    public synchronized SectorAnalysesResponse requestIndustryAnalysis(Integer sectorId, Integer industryId,
            SectorMarket market, AiProviderChoice choice) {
        return requestAnalysis(new AnalysisTarget(market, sectorId, industryId), choice);
    }

    private SectorAnalysesResponse requestAnalysis(AnalysisTarget target, AiProviderChoice choice) {
        Found found = findTarget(target);
        boolean alreadyRunning = choice.providers().stream()
                .anyMatch(provider -> pending.contains(new JobKey(target, provider)));
        if (alreadyRunning) {
            return toResponse(found);
        }
        List<AiProvider> candidates = new ArrayList<>();
        List<String> refusals = new ArrayList<>();
        HttpStatus refusalStatus = HttpStatus.SERVICE_UNAVAILABLE;
        for (AiProvider provider : choice.providers()) {
            if (!isConfigured(provider)) {
                refusals.add(nameOf(provider) + " is switched off or has no API key");
                continue;
            }
            Optional<String> limit = findLimit(new JobKey(target, provider));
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
        choice.providers().forEach(provider -> failures.remove(new JobKey(target, provider)));
        pending.add(new JobKey(target, candidates.get(0)));
        // Read before starting, so the answer shows the request as running.
        SectorAnalysesResponse response = toResponse(found);
        researchTaskRunner.run(AiMetrics.job("sector", () -> writeAnalysis(found, candidates)));
        return response;
    }

    // ---- Background work ----

    /** Tries the providers in order until one gives an analysis. */
    private void writeAnalysis(Found found, List<AiProvider> candidates) {
        for (int index = 0; index < candidates.size(); index++) {
            JobKey job = new JobKey(found.target(), candidates.get(index));
            pending.add(job);
            boolean isSaved = false;
            try {
                // A limit may have started while the request was waiting its turn.
                Optional<String> limit = findLimit(job);
                if (limit.isPresent()) {
                    fail(job, limit.get());
                    continue;
                }
                callProvider(job, found.subject());
                isSaved = true;
                // Another provider failing on the way is no news once there is an analysis.
                candidates.stream().filter(other -> other != job.provider())
                        .forEach(other -> failures.remove(new JobKey(found.target(), other)));
                return;
            } catch (AiProviderException exception) {
                if (exception.isRateLimited()) {
                    pause(job.provider(), exception);
                }
                fail(job, exception.getMessage());
                log.warn("Sector analysis failed: provider={} target={} reason={}", job.provider(), job.target(),
                        exception.getMessage());
            } catch (RuntimeException exception) {
                fail(job, "The analysis could not be saved");
                log.error("Sector analysis failed: provider={} target={} exceptionType={}", job.provider(),
                        job.target(), exception.getClass().getSimpleName());
            } finally {
                // The next provider is marked first, so a reader never sees a gap between the two.
                if (!isSaved && index + 1 < candidates.size()) {
                    pending.add(new JobKey(job.target(), candidates.get(index + 1)));
                }
                drafts.remove(job);
                pending.remove(job);
            }
        }
    }

    /**
     * Asks for each part of the provider and saves them as one analysis. Without the core part nothing is saved.
     * When an extra part is missing, a saved analysis that has extra sections is kept; otherwise what was written
     * is saved and the gap reported.
     */
    private void callProvider(JobKey job, AnalysisSubject subject) {
        SectorAnalysisClient client = findClient(job.provider()).orElseThrow();
        Set<String> models = new LinkedHashSet<>();
        SectorAnalysisContent content = null;
        SectorCompetition competition = null;
        SectorOutlook outlook = null;
        List<StockRow> stocks = List.of();
        List<AnalysisNewsItem> news = List.of();
        String gap = null;
        List<RawAnswers.Part> raw = new ArrayList<>();
        // An industry report is the shorter one: no outlook sections.
        List<SectorAnalysisPart> parts = client.parts().stream()
                .filter(part -> !job.target().isIndustry() || part != SectorAnalysisPart.OUTLOOK)
                .toList();
        if (parts.contains(SectorAnalysisPart.SECTIONS)) {
            news = newsClient.searchTopic(subject.isIndustry() ? subject.industryName() : subject.sectorName(),
                    job.target().market() == SectorMarket.INDIA);
        }
        for (SectorAnalysisPart part : parts) {
            try {
                if (part != SectorAnalysisPart.CORE) {
                    Optional<String> limit = findQuotaLimit(job.provider());
                    if (limit.isPresent()) {
                        gap = limit.get();
                        break;
                    }
                }
                aiApiCallRepository.save(new AiApiCall(job.provider(), clock.instant()));
                SectorAnalysisContent sofar = content;
                List<AnalysisNewsItem> found = news;
                SectorCompetition writtenCompetition = competition;
                SectorOutlook writtenOutlook = outlook;
                List<StockRow> writtenStocks = stocks;
                // The sections of earlier parts stay in view while this part is written.
                Function<String, Analysis> draft = json -> draftOf(job, switch (part) {
                    case CORE -> sectorAnalysisParser.parse(json);
                    case COMPETITION -> sofar.withExtraSections(sectorAnalysisParser.parseCompetition(json),
                            writtenOutlook, writtenStocks);
                    case OUTLOOK -> sofar.withExtraSections(writtenCompetition,
                            sectorAnalysisParser.parseOutlook(json), writtenStocks);
                    case STOCKS -> sofar.withExtraSections(writtenCompetition, writtenOutlook,
                            sectorAnalysisParser.parseStocks(json));
                    case SECTIONS -> sofar.withSections(sectorAnalysisParser.parseSections(json));
                });
                SectorAnalysisAnswer answer = client.fetchAnalysis(
                        sectorAnalysisPromptFactory.createPrompt(job.target().market(), subject, part, found)
                                .watchedBy(drafts.listener(job, draft)));
                switch (part) {
                    case CORE -> content = sectorAnalysisParser.parse(answer.json());
                    case COMPETITION -> competition = sectorAnalysisParser.parseCompetition(answer.json());
                    case OUTLOOK -> outlook = sectorAnalysisParser.parseOutlook(answer.json());
                    case STOCKS -> stocks = sectorAnalysisParser.parseStocks(answer.json());
                    case SECTIONS -> content = content.withSections(sectorAnalysisParser.parseSections(answer.json()));
                }
                models.add(answer.model());
                raw.add(new RawAnswers.Part(part.name(), answer.model(), answer.json()));
                drafts.put(job, draftOf(job, content.withExtraSections(competition, outlook, stocks)));
            } catch (AiProviderException exception) {
                if (part == SectorAnalysisPart.CORE) {
                    throw exception;
                }
                gap = exception.getMessage();
                log.warn("Sector analysis part failed: provider={} part={} target={} reason={}", job.provider(), part,
                        job.target(), gap);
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
        SectorAnalysisContent report = content.withExtraSections(competition, outlook, stocks).withNews(news);
        Instant writtenAt = RawAnswers.exact(clock.instant());
        researchStore.saveAnalysis(job.target(), job.provider(), String.join(", ", models),
                toJson(job.target().isIndustry() ? report.withoutIndustries() : report), writtenAt);
        rawAnswers.keep("sector", job.target().market() + ":" + job.target().sectorId() + ":" + job.target().industryId(),
                job.provider(), writtenAt, raw);
        if (gap != null) {
            failures.put(job, "Saved without some sections: " + gap);
        }
        log.info("Saved sector analysis: provider={} models={} target={} complete={}", job.provider(), models,
                job.target(), gap == null);
    }

    private Analysis draftOf(JobKey job, SectorAnalysisContent content) {
        return new Analysis(job.provider(), AnalysisDrafts.WRITING, null,
                job.target().isIndustry() ? content.withoutIndustries() : content, List.of());
    }

    private boolean hasSavedExtraSections(JobKey job) {
        return researchStore.findSavedAnalyses(job.target()).stream()
                .filter(analysis -> analysis.getProvider() == job.provider())
                .map(this::readAnalysis)
                .flatMap(Optional::stream)
                .anyMatch(analysis -> analysis.content().competition() != null
                        || analysis.content().outlook() != null
                        || !analysis.content().stocks().isEmpty());
    }

    private void fail(JobKey job, String reason) {
        boolean hasSaved = researchStore.findSavedAnalyses(job.target()).stream()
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
        boolean justFetched = researchStore.findSavedAnalyses(job.target()).stream()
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

    private Found findTarget(AnalysisTarget target) {
        ResearchSector sector = researchStore.findSector(target.market(), target.sectorId())
                .orElseThrow(() -> new ResourceNotFoundException("Sector not found: " + target.sectorId()));
        List<? extends ResearchIndustry> industries =
                researchStore.findIndustries(target.market(), target.sectorId());
        if (!target.isIndustry()) {
            return new Found(target, new AnalysisSubject(sector.getName(), null, sector.getDescription(),
                    industries.stream().map(ResearchIndustry::getName).toList()));
        }
        ResearchIndustry industry = industries.stream()
                .filter(candidate -> candidate.getId().equals(target.industryId()))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Industry not found: " + target.industryId()));
        return new Found(target, new AnalysisSubject(sector.getName(), industry.getName(),
                industry.getDescription(), List.of()));
    }

    private SectorAnalysesResponse toResponse(Found found) {
        AnalysisTarget target = found.target();
        // Running requests are read first: one that finishes in between then shows as running, not as missing.
        List<AiProvider> running = Arrays.stream(AiProvider.values())
                .filter(provider -> pending.contains(new JobKey(target, provider)))
                .toList();
        List<Analysis> saved = researchStore.findSavedAnalyses(target).stream()
                .sorted((first, second) -> first.getProvider().compareTo(second.getProvider()))
                .map(this::readAnalysis)
                .flatMap(Optional::stream)
                .map(analysis -> new Analysis(analysis.provider(), analysis.model(), analysis.generatedAt(),
                        analysis.content(), tickerChecker.checkTickers(target.market(), analysis.content())))
                .toList();
        List<Analysis> analyses = drafts.over(saved, provider -> new JobKey(target, provider), Analysis::provider);
        List<Failure> failed = Arrays.stream(AiProvider.values())
                .flatMap(provider -> Optional.ofNullable(failures.get(new JobKey(target, provider)))
                        .map(message -> new Failure(provider, message))
                        .stream())
                .toList();
        List<ProviderStatus> providers = Arrays.stream(AiProvider.values())
                .map(provider -> new ProviderStatus(provider, isConfigured(provider)))
                .toList();
        AnalysisSubject subject = found.subject();
        return new SectorAnalysesResponse(target.sectorId(), subject.sectorName(), target.industryId(),
                subject.industryName(), subject.description(), target.market(), analyses, running, failed, providers);
    }

    /** Without ticker checks. Empty for a saved row that can no longer be read, so it can be fetched again. */
    private Optional<Analysis> readAnalysis(SavedAnalysis analysis) {
        try {
            return Optional.of(new Analysis(analysis.getProvider(), analysis.getModel(), analysis.getGeneratedAt(),
                    sectorAnalysisParser.parse(analysis.getContent()), List.of()));
        } catch (AiProviderException exception) {
            log.warn("Unreadable saved sector analysis: provider={} analysisId={}", analysis.getProvider(),
                    analysis.getId());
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
        return provider.displayName();
    }

    private static String describe(Duration wait) {
        return wait.toSeconds() < 120 ? Math.max(wait.toSeconds(), 1) + " seconds" : wait.toMinutes() + " minutes";
    }
}
