package com.stocknews.ai;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * What has been written of the analyses being written now, so a reader does not wait for the whole answer. Kept in
 * memory only: an analysis is saved when it is complete.
 *
 * @param <K> one request of one provider
 * @param <A> an analysis as the API returns it
 */
public class AnalysisDrafts<K, A> {
    /** Stands for the model of a draft, which is known only when the answer is complete. A draft has no time either. */
    public static final String WRITING = "still writing";

    private final Map<K, A> drafts = new ConcurrentHashMap<>();

    public void put(K job, A draft) {
        drafts.put(job, draft);
    }

    /** Listens to an answer being written: each readable state of it becomes the job's draft. */
    public Consumer<String> listener(K job, Function<String, A> read) {
        return json -> {
            try {
                put(job, read.apply(json));
            } catch (RuntimeException notReadableYet) {
                // Too little is written, such as no summary yet. A draft must never fail the answer being written.
            }
        };
    }

    public void remove(K job) {
        drafts.remove(job);
    }

    /** The saved analyses, one for each provider at most, with a provider's draft in place of its saved one. */
    public List<A> over(List<A> saved, Function<AiProvider, K> jobOf, Function<A, AiProvider> providerOf) {
        return Arrays.stream(AiProvider.values())
                .flatMap(provider -> Optional.ofNullable(drafts.get(jobOf.apply(provider)))
                        .or(() -> saved.stream()
                                .filter(analysis -> providerOf.apply(analysis) == provider)
                                .findFirst())
                        .stream())
                .toList();
    }
}
