package com.stocknews.screener;

import com.stocknews.ai.RawAnswers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.ai.AiMetrics;
import com.stocknews.ai.AiApiCall;
import com.stocknews.ai.AiApiCallRepository;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderChoice;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.ResearchProperties;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.common.exception.ResearchRejectedException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * AI screens of the stock market. Reading a saved screen never calls a provider; a request waits for the provider to
 * answer, trying the chosen providers in order until one gives a usable list, and replaces the saved list
 * for the same filters. The free limits are shared with the other analyses through {@code ai_api_calls}.
 */
@Service
@Slf4j
public class ScreenerService {

    private final ScreenerResultRepository repository;
    private final AiApiCallRepository aiApiCallRepository;
    private final ScreenerPromptFactory promptFactory;
    private final ScreenerParser parser;
    private final ResearchProperties researchProperties;
    private final ObjectMapper objectMapper;
    private final List<SectorAnalysisClient> clients;
    private final RawAnswers rawAnswers;
    private final Clock clock;
    private final Map<AiProvider, Instant> pausedUntil = new ConcurrentHashMap<>();

    @Autowired
    public ScreenerService(ScreenerResultRepository repository, AiApiCallRepository aiApiCallRepository,
            ScreenerPromptFactory promptFactory, ScreenerParser parser, ResearchProperties researchProperties,
            ObjectMapper objectMapper, List<SectorAnalysisClient> clients,
            RawAnswers rawAnswers) {
        this(repository, aiApiCallRepository, promptFactory, parser, researchProperties, objectMapper, clients,
                Clock.systemUTC(), rawAnswers);
    }

    ScreenerService(ScreenerResultRepository repository, AiApiCallRepository aiApiCallRepository,
            ScreenerPromptFactory promptFactory, ScreenerParser parser, ResearchProperties researchProperties,
            ObjectMapper objectMapper, List<SectorAnalysisClient> clients, Clock clock,
            RawAnswers rawAnswers) {
        this.rawAnswers = rawAnswers;
        this.repository = repository;
        this.aiApiCallRepository = aiApiCallRepository;
        this.promptFactory = promptFactory;
        this.parser = parser;
        this.researchProperties = researchProperties;
        this.objectMapper = objectMapper;
        this.clients = List.copyOf(clients);
        this.clock = clock;
    }

    /** The saved screen of these filters; never calls a provider. */
    public List<ScreenerResultResponse> getSaved(ScreenerRequest request) {
        return repository.findByScreenKey(keyOf(request)).stream()
                .sorted((first, second) -> first.getProvider().compareTo(second.getProvider()))
                .map(saved -> toResponse(request.market(), saved))
                .flatMap(Optional::stream)
                .toList();
    }

    /**
     * Asks the providers for a new list, in order, until one answers.
     *
     * @throws ResearchRejectedException when no chosen provider may be called now, or none gave a usable list
     */
    public ScreenerResultResponse screen(ScreenerRequest request, AiProviderChoice choice) {
        String key = keyOf(request);
        List<String> refusals = new ArrayList<>();
        HttpStatus refusalStatus = HttpStatus.SERVICE_UNAVAILABLE;
        for (AiProvider provider : choice.providers()) {
            Optional<SectorAnalysisClient> client = findClient(provider).filter(SectorAnalysisClient::isConfigured);
            if (client.isEmpty()) {
                refusals.add(nameOf(provider) + " is switched off or has no API key");
                continue;
            }
            Optional<String> limit = findLimit(key, provider);
            if (limit.isPresent()) {
                refusals.add(limit.get());
                refusalStatus = HttpStatus.TOO_MANY_REQUESTS;
                continue;
            }
            try {
                return callProvider(request, key, client.get());
            } catch (AiProviderException exception) {
                if (exception.isRateLimited()) {
                    pause(provider, exception);
                    refusalStatus = HttpStatus.TOO_MANY_REQUESTS;
                } else if (refusalStatus != HttpStatus.TOO_MANY_REQUESTS) {
                    refusalStatus = HttpStatus.BAD_GATEWAY;
                }
                refusals.add(nameOf(provider) + ": " + exception.getMessage());
                log.warn("Screener failed: provider={} reason={}", provider, exception.getMessage());
            }
        }
        throw new ResearchRejectedException(refusalStatus, String.join(". ", refusals) + ".");
    }

    private ScreenerResultResponse callProvider(ScreenerRequest request, String key, SectorAnalysisClient client) {
        aiApiCallRepository.save(new AiApiCall(client.provider(), clock.instant()));
        SectorAnalysisAnswer answer = AiMetrics.as("screener",
                () -> client.fetchAnalysis(promptFactory.createPrompt(request)));
        ScreenerContent content = parser.parse(answer.json());
        ScreenerResult saved = repository.findByScreenKeyAndProvider(key, client.provider())
                .orElseGet(ScreenerResult::new);
        saved.setScreenKey(key);
        saved.setProvider(client.provider());
        saved.setModel(answer.model());
        saved.setContent(toJson(content));
        Instant writtenAt = RawAnswers.exact(clock.instant());
        saved.setGeneratedAt(writtenAt);
        repository.save(saved);
        repository.deleteByScreenKeyAndProviderNot(key, client.provider());
        rawAnswers.keep("screener", key, client.provider(), writtenAt,
                List.of(new RawAnswers.Part("ANSWER", answer.model(), answer.json())));
        log.info("Saved screen: provider={} model={} market={} stocks={}", client.provider(), answer.model(),
                request.market(), content.stocks().size());
        return new ScreenerResultResponse(request.market(), saved.getProvider(), saved.getModel(),
                saved.getGeneratedAt(), content);
    }

    private void pause(AiProvider provider, AiProviderException exception) {
        Duration wait = exception.getRetryAfter().orElse(Duration.ofMinutes(researchProperties.getPauseMinutes()));
        pausedUntil.put(provider, clock.instant().plus(wait));
        log.warn("AI provider paused: provider={} seconds={}", provider, wait.toSeconds());
    }

    /** Why the provider must not be called for these filters now; empty when it may. */
    private Optional<String> findLimit(String key, AiProvider provider) {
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
        Instant cooldownStart = now.minusSeconds(researchProperties.getCooldownSeconds());
        boolean justFetched = repository.findByScreenKeyAndProvider(key, provider)
                .map(saved -> saved.getGeneratedAt().isAfter(cooldownStart))
                .orElse(false);
        return justFetched
                ? Optional.of(nameOf(provider) + " just screened these filters; wait a moment")
                : Optional.empty();
    }

    private Optional<SectorAnalysisClient> findClient(AiProvider provider) {
        return clients.stream().filter(client -> client.provider() == provider).findFirst();
    }

    /** The market and the chosen filters, lower case with single spaces, so the same choices find the same row. */
    static String keyOf(ScreenerRequest request) {
        String filters = request.chosen().entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining(";"));
        return (request.market().name() + "|" + filters).toLowerCase(Locale.ROOT);
    }

    /** Empty for a saved row that can no longer be read, so it can be fetched again. */
    private Optional<ScreenerResultResponse> toResponse(ScreenerMarket market, ScreenerResult saved) {
        try {
            return Optional.of(new ScreenerResultResponse(market, saved.getProvider(), saved.getModel(),
                    saved.getGeneratedAt(), parser.parse(saved.getContent())));
        } catch (AiProviderException exception) {
            log.warn("Unreadable saved screen: provider={} screenId={}", saved.getProvider(), saved.getId());
            return Optional.empty();
        }
    }

    private String toJson(ScreenerContent content) {
        try {
            return objectMapper.writeValueAsString(content);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot write the screen as JSON", exception);
        }
    }

    private static String nameOf(AiProvider provider) {
        return provider.displayName();
    }

    private static String describe(Duration wait) {
        return wait.toSeconds() < 120 ? Math.max(wait.toSeconds(), 1) + " seconds" : wait.toMinutes() + " minutes";
    }
}
