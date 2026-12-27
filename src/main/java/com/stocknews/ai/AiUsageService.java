package com.stocknews.ai;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/** Counts the requests sent to each AI model a day and keeps the daily limit its provider reports, for the Admin page. */
@Service
public class AiUsageService {
    /** Gemini's requests a day start again at midnight Pacific time; the same day is used for every provider. */
    static final ZoneId QUOTA_ZONE = ZoneId.of("America/Los_Angeles");

    private final AiModelUsageRepository usageRepository;
    private final AiApiCallRepository callRepository;
    private final ResearchProperties researchProperties;
    private final GeminiProperties gemini;
    private final GroqProperties groq;
    private final TransactionTemplate transaction;
    private final Clock clock;

    @Autowired
    public AiUsageService(AiModelUsageRepository usageRepository, AiApiCallRepository callRepository,
            ResearchProperties researchProperties, GeminiProperties gemini, GroqProperties groq,
            PlatformTransactionManager transactionManager) {
        this(usageRepository, callRepository, researchProperties, gemini, groq, transactionManager, Clock.systemUTC());
    }

    AiUsageService(AiModelUsageRepository usageRepository, AiApiCallRepository callRepository,
            ResearchProperties researchProperties, GeminiProperties gemini, GroqProperties groq,
            PlatformTransactionManager transactionManager, Clock clock) {
        this.usageRepository = usageRepository;
        this.callRepository = callRepository;
        this.researchProperties = researchProperties;
        this.gemini = gemini;
        this.groq = groq;
        this.transaction = new TransactionTemplate(transactionManager);
        // The count stays when the work around the request is rolled back.
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    /** dayStartedAt and resetsAt bound the day the models' requests are counted in. */
    public record Usage(Instant dayStartedAt, Instant resetsAt, List<ProviderUsage> providers) {
    }

    /** appRequests of appLimit: this app's own limit on the provider, in any 24 hours. */
    public record ProviderUsage(AiProvider provider, long appRequests, int appLimit, List<ModelUsage> models) {
    }

    /**
     * dailyLimit and remaining are the provider's own figures, null while it has not reported them. limitReachedAt is set while
     * the provider refuses requests because a daily limit is used up.
     */
    public record ModelUsage(String model, int requests, int refused, Integer dailyLimit, Integer remaining,
            Instant limitReachedAt, Instant lastRequestAt) {
    }

    /** One request was sent; status is that of its answer, 0 without one. Synchronized: analyses send several at once, and the first to a model adds its row. */
    public synchronized void record(AiProvider provider, String model, int status, AiReportedLimit reported) {
        Instant now = clock.instant();
        LocalDate day = LocalDate.ofInstant(now, QUOTA_ZONE);
        transaction.executeWithoutResult(work -> {
            AiModelUsage usage = usageRepository.findByProviderAndModel(provider, model)
                    .orElseGet(() -> new AiModelUsage(provider, model));
            usage.add(day, status, reported, now);
            usageRepository.save(usage);
        });
    }

    public Usage today() {
        Instant now = clock.instant();
        LocalDate day = LocalDate.ofInstant(now, QUOTA_ZONE);
        List<AiModelUsage> rows = usageRepository.findAll();
        List<ProviderUsage> providers = Arrays.stream(AiProvider.values())
                .map(provider -> new ProviderUsage(provider,
                        callRepository.countByProviderAndCalledAtAfter(provider, now.minus(Duration.ofDays(1))),
                        researchProperties.getDailyCallLimit(), modelsOf(provider, rows, day)))
                .toList();
        return new Usage(day.atStartOfDay(QUOTA_ZONE).toInstant(), day.plusDays(1).atStartOfDay(QUOTA_ZONE).toInstant(),
                providers);
    }

    /** The configured models first, also without a request today, then others that were asked today. */
    private List<ModelUsage> modelsOf(AiProvider provider, List<AiModelUsage> rows, LocalDate day) {
        List<AiModelUsage> own = rows.stream().filter(row -> row.getProvider() == provider).toList();
        Stream<String> askedToday = own.stream().filter(row -> row.getDay().equals(day)).map(AiModelUsage::getModel);
        return Stream.concat(configuredModels(provider), askedToday)
                .filter(model -> model != null && !model.isBlank())
                .distinct()
                .map(model -> own.stream().filter(row -> row.getModel().equals(model)).findFirst()
                        .map(row -> toUsage(row, day))
                        .orElseGet(() -> new ModelUsage(model, 0, 0, null, null, null, null)))
                .toList();
    }

    /** Counts of an earlier day are over, although the row keeps them until the next request; the limit still holds. */
    private static ModelUsage toUsage(AiModelUsage row, LocalDate day) {
        return row.getDay().equals(day)
                ? new ModelUsage(row.getModel(), row.getRequests(), row.getRefused(), row.getDailyLimit(), row.getRemaining(),
                        row.getLimitReachedAt(), row.getLastRequestAt())
                : new ModelUsage(row.getModel(), 0, 0, row.getDailyLimit(), null, null, null);
    }

    private Stream<String> configuredModels(AiProvider provider) {
        return switch (provider) {
            case GEMINI -> Stream.of(gemini.getModel(), gemini.getFallbackModel());
            case GROQ -> Stream.of(groq.getModel());
            case CLAUDE -> Stream.empty();
        };
    }
}
