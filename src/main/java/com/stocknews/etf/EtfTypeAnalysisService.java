package com.stocknews.etf;

import com.stocknews.ai.RawAnswers;
import com.stocknews.ai.StockRow;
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
import com.stocknews.common.model.SectorMarket;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.etf.EtfTypeAnalysesResponse.Analysis;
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
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Saved AI analyses of ETF types, and requests for new ones. Reading never calls a provider. A request runs in the
 * background on the same single worker as the sector analyses, so the providers' free limits are shared; which
 * requests are running or failed is kept in memory, so a restart forgets them.
 */
@Service
@Slf4j
public class EtfTypeAnalysisService {

    private record JobKey(SectorMarket market, String key, AiProvider provider) {
    }

    private final EtfTypeAnalysisRepository repository;
    private final AiApiCallRepository aiApiCallRepository;
    private final EtfTypeAnalysisPromptFactory promptFactory;
    private final EtfTypeAnalysisParser parser;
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
    public EtfTypeAnalysisService(EtfTypeAnalysisRepository repository, AiApiCallRepository aiApiCallRepository,
            EtfTypeAnalysisPromptFactory promptFactory, EtfTypeAnalysisParser parser,
            ResearchTaskRunner researchTaskRunner, ResearchProperties researchProperties, ObjectMapper objectMapper,
            List<SectorAnalysisClient> clients,
            RawAnswers rawAnswers) {
        this(repository, aiApiCallRepository, promptFactory, parser, researchTaskRunner, researchProperties,
                objectMapper, clients, Clock.systemUTC(), rawAnswers);
    }

    EtfTypeAnalysisService(EtfTypeAnalysisRepository repository, AiApiCallRepository aiApiCallRepository,
            EtfTypeAnalysisPromptFactory promptFactory, EtfTypeAnalysisParser parser,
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

    public EtfTypeAnalysesResponse getAnalyses(SectorMarket market, String name) {
        return toResponse(market, name);
    }

    /**
     * Starts writing a new analysis and returns at once. Does nothing when one of the chosen providers is already
     * writing this analysis.
     *
     * @param symbols the ETFs the analyst keeps in the type; the prompt shows them as data
     * @throws ResearchRejectedException when no chosen provider may be called now
     */
    public synchronized EtfTypeAnalysesResponse requestAnalysis(SectorMarket market, String name, List<String> symbols,
            AiProviderChoice choice) {
        String key = keyOf(name);
        boolean alreadyRunning = choice.providers().stream()
                .anyMatch(provider -> pending.contains(new JobKey(market, key, provider)));
        if (alreadyRunning) {
            return toResponse(market, name);
        }
        List<AiProvider> candidates = new ArrayList<>();
        List<String> refusals = new ArrayList<>();
        HttpStatus refusalStatus = HttpStatus.SERVICE_UNAVAILABLE;
        for (AiProvider provider : choice.providers()) {
            if (!isConfigured(provider)) {
                refusals.add(nameOf(provider) + " is switched off or has no API key");
                continue;
            }
            Optional<String> limit = findLimit(new JobKey(market, key, provider));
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
        choice.providers().forEach(provider -> failures.remove(new JobKey(market, key, provider)));
        pending.add(new JobKey(market, key, candidates.get(0)));
        EtfTypeAnalysesResponse response = toResponse(market, name);
        List<String> tickers = List.copyOf(symbols);
        researchTaskRunner.run(AiMetrics.job("etf_type", () -> writeAnalysis(market, name, tickers, candidates)));
        return response;
    }

    // ---- Background work ----

    /** Tries the providers in order until one gives an analysis. */
    private void writeAnalysis(SectorMarket market, String name, List<String> symbols, List<AiProvider> candidates) {
        String key = keyOf(name);
        for (int index = 0; index < candidates.size(); index++) {
            JobKey job = new JobKey(market, key, candidates.get(index));
            pending.add(job);
            boolean isSaved = false;
            try {
                Optional<String> limit = findLimit(job);
                if (limit.isPresent()) {
                    fail(job, limit.get());
                    continue;
                }
                callProvider(job, name, symbols);
                isSaved = true;
                // Another provider failing on the way is no news once there is an analysis.
                candidates.stream().filter(other -> other != job.provider())
                        .forEach(other -> failures.remove(new JobKey(market, key, other)));
                return;
            } catch (AiProviderException exception) {
                if (exception.isRateLimited()) {
                    pause(job.provider(), exception);
                }
                fail(job, exception.getMessage());
                log.warn("ETF type analysis failed: provider={} market={} type={} reason={}", job.provider(), market,
                        key, exception.getMessage());
            } catch (RuntimeException exception) {
                fail(job, "The analysis could not be saved");
                log.error("ETF type analysis failed: provider={} market={} type={} exceptionType={}", job.provider(),
                        market, key, exception.getClass().getSimpleName());
            } finally {
                // The next provider is marked first, so a reader never sees a gap between the two.
                if (!isSaved && index + 1 < candidates.size()) {
                    pending.add(new JobKey(market, key, candidates.get(index + 1)));
                }
                drafts.remove(job);
                pending.remove(job);
            }
        }
    }

    /**
     * Writes the first part, and the others when the provider writes them. When one of those is missing, a saved
     * analysis that has extra sections is kept; otherwise what was written is saved and the gap reported.
     */
    private void callProvider(JobKey job, String name, List<String> symbols) {
        SectorAnalysisClient client = findClient(job.provider()).orElseThrow();
        boolean writesExtra = client.parts().size() > 1;
        Set<String> models = new LinkedHashSet<>();
        EtfTypeAnalysisContent content = null;
        EtfTypeAnalysisContent extra = null;
        List<StockRow> stocks = List.of();
        List<RawAnswers.Part> raw = new ArrayList<>();
        String gap = null;
        for (EtfTypePart part : EtfTypePart.values()) {
            if (part != EtfTypePart.CORE && !writesExtra) {
                break;
            }
            try {
                if (part != EtfTypePart.CORE) {
                    Optional<String> limit = findQuotaLimit(job.provider());
                    if (limit.isPresent()) {
                        gap = limit.get();
                        break;
                    }
                }
                aiApiCallRepository.save(new AiApiCall(job.provider(), clock.instant()));
                EtfTypeAnalysisContent sofar = content;
                EtfTypeAnalysisContent writtenExtra = extra;
                // The sections of earlier parts stay in view while this part is written.
                Function<String, Analysis> draft = json -> draftOf(job, switch (part) {
                    case CORE -> parser.parse(json);
                    case EXTRA -> sofar.withExtraSections(parser.parseExtra(json));
                    case STOCKS -> (writtenExtra == null ? sofar : sofar.withExtraSections(writtenExtra))
                            .withStocks(parser.parseStocks(json));
                });
                SectorAnalysisAnswer answer = client.fetchAnalysis(
                        promptFactory.createPrompt(job.market(), name, symbols, part)
                                .watchedBy(drafts.listener(job, draft)));
                switch (part) {
                    case CORE -> content = parser.parse(answer.json());
                    case EXTRA -> extra = parser.parseExtra(answer.json());
                    case STOCKS -> stocks = parser.parseStocks(answer.json());
                }
                models.add(answer.model());
                raw.add(new RawAnswers.Part(part.name(), answer.model(), answer.json()));
                drafts.put(job, draftOf(job,
                        (extra == null ? content : content.withExtraSections(extra)).withStocks(stocks)));
            } catch (AiProviderException exception) {
                if (part == EtfTypePart.CORE) {
                    throw exception;
                }
                gap = exception.getMessage();
                log.warn("ETF type analysis part failed: provider={} part={} type={} reason={}", job.provider(), part,
                        job.key(), gap);
                if (exception.isRateLimited()) {
                    pause(job.provider(), exception);
                }
                break;
            }
        }
        if (content == null) {
            throw new AiProviderException(nameOf(job.provider()) + " returned no analysis");
        }
        if (gap != null && hasSavedExtraSections(job)) {
            throw new AiProviderException("Some sections could not be written: " + gap);
        }
        EtfTypeAnalysisContent report = extra == null ? content : content.withExtraSections(extra);
        report = report.withStocks(stocks);
        EtfTypeAnalysis saved = repository.findByMarketAndTypeKeyAndProvider(job.market(), job.key(), job.provider())
                .orElseGet(EtfTypeAnalysis::new);
        saved.setMarket(job.market());
        saved.setTypeKey(job.key());
        saved.setTypeName(name);
        saved.setProvider(job.provider());
        saved.setModel(String.join(", ", models));
        saved.setContent(toJson(report));
        Instant writtenAt = RawAnswers.exact(clock.instant());
        saved.setGeneratedAt(writtenAt);
        repository.save(saved);
        repository.deleteByMarketAndTypeKeyAndProviderNot(job.market(), job.key(), job.provider());
        rawAnswers.keep("etf-type", job.market() + ":" + job.key(), job.provider(), writtenAt, raw);
        if (gap != null) {
            failures.put(job, "Saved without some sections: " + gap);
        }
        log.info("Saved ETF type analysis: provider={} models={} market={} type={} complete={}", job.provider(), models,
                job.market(), job.key(), gap == null);
    }

    private static Analysis draftOf(JobKey job, EtfTypeAnalysisContent content) {
        return new Analysis(job.provider(), AnalysisDrafts.WRITING, null, content);
    }

    private boolean hasSavedExtraSections(JobKey job) {
        return repository.findByMarketAndTypeKeyAndProvider(job.market(), job.key(), job.provider())
                .flatMap(this::readAnalysis)
                .map(analysis -> hasExtraSections(analysis.content()))
                .orElse(false);
    }

    private static boolean hasExtraSections(EtfTypeAnalysisContent content) {
        return content.costs() != null || content.lifeCycle() != null || content.performance() != null
                || !content.indices().isEmpty() || !content.howItWorks().isEmpty() || !content.stocks().isEmpty();
    }

    private void fail(JobKey job, String reason) {
        boolean hasSaved = repository.findByMarketAndTypeKeyAndProvider(job.market(), job.key(), job.provider())
                .isPresent();
        failures.put(job, hasSaved ? reason + ". The saved analysis is unchanged" : reason);
    }

    private void pause(AiProvider provider, AiProviderException exception) {
        Duration wait = exception.getRetryAfter()
                .orElse(Duration.ofMinutes(researchProperties.getPauseMinutes()));
        pausedUntil.put(provider, clock.instant().plus(wait));
        log.warn("AI provider paused: provider={} seconds={}", provider, wait.toSeconds());
    }

    // ---- Limits ----

    /** Why the provider must not be called for this ETF type now; empty when it may. */
    private Optional<String> findLimit(JobKey job) {
        Optional<String> quotaLimit = findQuotaLimit(job.provider());
        if (quotaLimit.isPresent()) {
            return quotaLimit;
        }
        Instant cooldownStart = clock.instant().minusSeconds(researchProperties.getCooldownSeconds());
        boolean justFetched = repository.findByMarketAndTypeKeyAndProvider(job.market(), job.key(), job.provider())
                .map(analysis -> analysis.getGeneratedAt().isAfter(cooldownStart))
                .orElse(false);
        return justFetched
                ? Optional.of(nameOf(job.provider()) + " analysis was just fetched; wait a moment")
                : Optional.empty();
    }

    /** Why the provider must not be called at all now: a pause after a rate limit, or the app's daily limit. */
    private Optional<String> findQuotaLimit(AiProvider provider) {
        Instant now = clock.instant();
        Instant pauseEnd = pausedUntil.get(provider);
        if (pauseEnd != null && pauseEnd.isAfter(now)) {
            return Optional.of(nameOf(provider) + " reached its free limit; try again in "
                    + describe(Duration.between(now, pauseEnd)));
        }
        long calls = aiApiCallRepository.countByProviderAndCalledAtAfter(provider, now.minus(Duration.ofDays(1)));
        if (calls >= researchProperties.getDailyCallLimit()) {
            return Optional.of(nameOf(provider) + " reached this app's limit of "
                    + researchProperties.getDailyCallLimit() + " requests in 24 hours");
        }
        return Optional.empty();
    }

    private boolean isConfigured(AiProvider provider) {
        return findClient(provider).map(SectorAnalysisClient::isConfigured).orElse(false);
    }

    private Optional<SectorAnalysisClient> findClient(AiProvider provider) {
        return clients.stream().filter(client -> client.provider() == provider).findFirst();
    }

    // ---- Mapping ----

    /** The name in lower case with single spaces; the type names of a market are unique ignoring case. */
    static String keyOf(String name) {
        return name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private EtfTypeAnalysesResponse toResponse(SectorMarket market, String name) {
        String key = keyOf(name);
        // Running requests are read first: one that finishes in between then shows as running, not as missing.
        List<AiProvider> running = Arrays.stream(AiProvider.values())
                .filter(provider -> pending.contains(new JobKey(market, key, provider)))
                .toList();
        List<Analysis> saved = repository.findByMarketAndTypeKey(market, key).stream()
                .sorted((first, second) -> first.getProvider().compareTo(second.getProvider()))
                .map(this::readAnalysis)
                .flatMap(Optional::stream)
                .toList();
        List<Analysis> analyses = drafts.over(saved, provider -> new JobKey(market, key, provider), Analysis::provider);
        List<Failure> failed = Arrays.stream(AiProvider.values())
                .flatMap(provider -> Optional.ofNullable(failures.get(new JobKey(market, key, provider)))
                        .map(message -> new Failure(provider, message))
                        .stream())
                .toList();
        List<ProviderStatus> providers = Arrays.stream(AiProvider.values())
                .map(provider -> new ProviderStatus(provider, isConfigured(provider)))
                .toList();
        return new EtfTypeAnalysesResponse(market, name, analyses, running, failed, providers);
    }

    /** Empty for a saved row that can no longer be read, so it can be fetched again. */
    private Optional<Analysis> readAnalysis(EtfTypeAnalysis analysis) {
        try {
            return Optional.of(new Analysis(analysis.getProvider(), analysis.getModel(), analysis.getGeneratedAt(),
                    parser.parse(analysis.getContent())));
        } catch (AiProviderException exception) {
            log.warn("Unreadable saved ETF type analysis: provider={} analysisId={}", analysis.getProvider(),
                    analysis.getId());
            return Optional.empty();
        }
    }

    private String toJson(EtfTypeAnalysisContent content) {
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
