package com.stocknews.mutualfund;

import java.time.Duration;
import java.util.Optional;

/** The mutual fund provider gave no usable answer. The message is safe to show: it holds no response content. */
public class MutualFundSourceException extends RuntimeException {
    private final boolean rateLimited;
    private final transient Duration retryAfter;

    public MutualFundSourceException(String message, Throwable cause) {
        this(message, false, null, cause);
    }

    private MutualFundSourceException(String message, boolean rateLimited, Duration retryAfter, Throwable cause) {
        super(message, cause);
        this.rateLimited = rateLimited;
        this.retryAfter = retryAfter;
    }

    /** The provider answered 429: it must not be called again until the wait is over, and never retried. */
    public static MutualFundSourceException rateLimit(String message, Duration retryAfter) {
        return new MutualFundSourceException(message, true, retryAfter, null);
    }

    public boolean isRateLimited() {
        return rateLimited;
    }

    /** The wait the provider asked for, when it named one. */
    public Optional<Duration> getRetryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
