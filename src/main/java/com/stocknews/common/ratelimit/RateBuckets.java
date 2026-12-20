package com.stocknews.common.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.time.Duration;

/**
 * One token bucket per key (for example {@code ai:user:7}): it holds {@code perMinute} tokens, which refill evenly over a
 * minute, so a burst up to the limit is allowed and then one call every {@code 60 / perMinute} seconds. A key that is not
 * used for ten minutes is forgotten, and there are at most {@value #MOST_KEYS} keys, so the memory is bounded however many
 * addresses call.
 */
final class RateBuckets {
    private static final int MOST_KEYS = 50_000;
    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .maximumSize(MOST_KEYS)
            .expireAfterAccess(Duration.ofMinutes(10))
            .build();

    ConsumptionProbe tryConsume(String key, int perMinute) {
        Bucket bucket = buckets.get(key, ignored -> Bucket.builder()
                .addLimit(limit -> limit.capacity(perMinute).refillGreedy(perMinute, Duration.ofMinutes(1)))
                .build());
        return bucket.tryConsumeAndReturnRemaining(1);
    }
}
