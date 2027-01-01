package com.stocknews.ai;

import com.stocknews.common.exception.ResearchRejectedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** Asks the chosen providers one after the other until one answers, for short requests that the caller waits for. */
@Component
@RequiredArgsConstructor
@Slf4j
public class AiRequestRunner {
    private final List<SectorAnalysisClient> clients;
    private final AiApiCallRepository aiApiCallRepository;
    private final ResearchProperties researchProperties;
    private final Map<AiProvider, Instant> pausedUntil = new ConcurrentHashMap<>();

    /**
     * @param kind     what is asked for, in the metrics and the log
     * @param obstacle why a provider cannot do this request; empty when it can
     * @param request  asks the provider and checks its answer; throws {@link AiProviderException} for an unusable one
     * @throws ResearchRejectedException when no provider gave a usable answer, with the reason of each
     */
    public <T> T ask(AiProviderChoice choice, String kind, Function<SectorAnalysisClient, Optional<String>> obstacle,
            Function<SectorAnalysisClient, T> request) {
        List<String> refusals = new ArrayList<>();
        boolean limited = false;
        for (AiProvider provider : choice.providers()) {
            SectorAnalysisClient client = clients.stream().filter(each -> each.provider() == provider).findFirst().orElse(null);
            if (client == null || !client.isConfigured()) {
                refusals.add(provider.displayName() + " is switched off or has no API key");
                continue;
            }
            Optional<String> reason = obstacle.apply(client).or(() -> findLimit(provider));
            if (reason.isPresent()) {
                refusals.add(reason.get());
                continue;
            }
            try {
                aiApiCallRepository.save(new AiApiCall(provider, Instant.now()));
                return AiMetrics.as(kind, () -> request.apply(client));
            } catch (AiProviderException exception) {
                if (exception.isRateLimited()) {
                    limited = true;
                    pausedUntil.put(provider, Instant.now().plus(exception.getRetryAfter()
                            .orElse(Duration.ofMinutes(researchProperties.getPauseMinutes()))));
                }
                refusals.add(provider.displayName() + ": " + exception.getMessage());
                log.warn("AI request failed: kind={} provider={} reason={}", kind, provider, exception.getMessage());
            }
        }
        throw new ResearchRejectedException(limited ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.SERVICE_UNAVAILABLE,
                String.join(". ", refusals) + ".");
    }

    private Optional<String> findLimit(AiProvider provider) {
        String name = provider.displayName();
        Instant now = Instant.now();
        if (pausedUntil.getOrDefault(provider, Instant.MIN).isAfter(now)) {
            return Optional.of(name + " reached its free limit; try again in a few minutes");
        }
        long calls = aiApiCallRepository.countByProviderAndCalledAtAfter(provider, now.minus(Duration.ofDays(1)));
        int limit = researchProperties.dailyCallLimitOf(provider);
        return calls < limit ? Optional.empty()
                : Optional.of(name + " reached this app's limit of " + limit + " requests in 24 hours");
    }
}
