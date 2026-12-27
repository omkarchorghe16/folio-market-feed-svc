package com.stocknews.ai;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * Times what an AI analysis costs, for the "AI analysis" dashboard in Grafana and the log line of every provider call.
 *
 * <ul>
 *   <li>{@code folio_ai_request_seconds{provider,type,outcome}}: one request to a provider, from asking to the full answer.</li>
 *   <li>{@code folio_ai_wait_seconds{provider}}: how long a request waited for a free slot at its provider.</li>
 *   <li>{@code folio_ai_job_seconds{type,outcome}}: a whole background analysis (news, every provider tried, parsing, saving).</li>
 *   <li>{@code folio_ai_fallback_total{type,from,to}}: a second provider was asked after the first gave nothing.</li>
 * </ul>
 *
 * The type is the kind of analysis ({@code sector}, {@code stock}, ...), carried to the provider call on the thread. It is a
 * static holder so the seven analysis services and the two clients need no new constructor argument; {@link AiMetricsConfig}
 * hands it the application's registry. Before that (plain unit tests) it records into a private registry.
 */
@Slf4j
public final class AiMetrics {

    static final Duration[] BUCKETS = {Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofSeconds(5),
            Duration.ofSeconds(10), Duration.ofSeconds(20), Duration.ofSeconds(30), Duration.ofSeconds(60),
            Duration.ofSeconds(90), Duration.ofSeconds(120), Duration.ofSeconds(180), Duration.ofSeconds(300)};
    private static final String UNKNOWN = "other";

    private static final class Job {
        private final String type;
        private AiProvider firstProvider;
        private boolean answered;

        private Job(String type) {
            this.type = type;
        }
    }

    private static final ThreadLocal<Job> CURRENT = new ThreadLocal<>();
    private static volatile MeterRegistry registry = new SimpleMeterRegistry();

    private AiMetrics() {
    }

    static void use(MeterRegistry meters) {
        registry = meters;
    }

    /** The task, run as one analysis of this type: its whole duration is recorded when it ends. */
    public static Runnable job(String type, Runnable task) {
        return () -> {
            Job previous = CURRENT.get();
            Job job = new Job(type);
            CURRENT.set(job);
            long started = System.nanoTime();
            String outcome = "failed";
            try {
                task.run();
                outcome = job.answered ? "answered" : "failed";
            } finally {
                Timer.builder("folio.ai.job").tag("type", type).tag("outcome", outcome)
                        .description("A whole background AI analysis, all providers tried").serviceLevelObjectives(BUCKETS)
                        .register(registry).record(Duration.ofNanos(System.nanoTime() - started));
                restore(previous);
            }
        };
    }

    /** The supplier, run as a call of this type (for work that is not a background analysis). */
    public static <T> T as(String type, Supplier<T> call) {
        Job previous = CURRENT.get();
        CURRENT.set(new Job(type));
        try {
            return call.get();
        } finally {
            restore(previous);
        }
    }

    /** One request to a provider: times it, counts a fallback when it follows another provider's, and logs one line. */
    public static SectorAnalysisAnswer request(AiProvider provider, Supplier<SectorAnalysisAnswer> call) {
        Job job = CURRENT.get();
        String type = job == null ? UNKNOWN : job.type;
        if (job != null) {
            if (job.firstProvider == null) {
                job.firstProvider = provider;
            } else if (job.firstProvider != provider) {
                Counter.builder("folio.ai.fallback").tag("type", type).tag("from", job.firstProvider.name())
                        .tag("to", provider.name()).description("A second provider asked after the first gave nothing")
                        .register(registry).increment();
                job.firstProvider = provider;
            }
        }
        long started = System.nanoTime();
        String outcome = "success";
        String model = "";
        try {
            SectorAnalysisAnswer answer = call.get();
            model = answer.model();
            if (job != null) {
                job.answered = true;
            }
            return answer;
        } catch (AiProviderException exception) {
            outcome = outcomeOf(exception);
            throw exception;
        } catch (RuntimeException exception) {
            outcome = "error";
            throw exception;
        } finally {
            Duration took = Duration.ofNanos(System.nanoTime() - started);
            Timer.builder("folio.ai.request").tag("provider", provider.name()).tag("type", type).tag("outcome", outcome)
                    .description("One request to an AI provider, from asking to the full answer")
                    .serviceLevelObjectives(BUCKETS).register(registry).record(took);
            log.info("AI request finished: provider={} model={} type={} outcome={} durationMs={}", provider, model, type,
                    outcome, took.toMillis());
        }
    }

    /** How long a request waited for a free slot at its provider before it was sent. */
    public static void waited(AiProvider provider, long nanos) {
        Timer.builder("folio.ai.wait").tag("provider", provider.name())
                .description("Time a request waited for a free slot at its provider").serviceLevelObjectives(BUCKETS)
                .register(registry).record(Duration.ofNanos(nanos));
    }

    /** Gemini switched to its next model because one was busy, failing or at its limit. */
    public static void modelFallback(AiProvider provider) {
        Counter.builder("folio.ai.model.fallback").tag("provider", provider.name())
                .description("The provider's next model was asked because one was busy, failing or at its limit")
                .register(registry).increment();
    }

    static String outcomeOf(AiProviderException exception) {
        if (exception.isRateLimited()) {
            return "rate_limited";
        }
        if (exception.isTemporary()) {
            return "temporary";
        }
        return exception.isInvalidAnswer() ? "invalid_answer" : "error";
    }

    private static void restore(Job previous) {
        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }
}
