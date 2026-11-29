package com.stocknews.ai;

import java.time.Duration;
import java.util.Optional;

/** An AI provider gave no usable answer. The message is safe to show to the user: it holds no response content. */
public class AiProviderException extends RuntimeException {
    private final boolean rateLimited;
    private final boolean temporary;
    private final transient Duration retryAfter;

    public AiProviderException(String message) {
        this(message, false, false, null, null);
    }

    public AiProviderException(String message, Throwable cause) {
        this(message, false, false, null, cause);
    }

    private AiProviderException(String message, boolean rateLimited, boolean temporary, Duration retryAfter,
            Throwable cause) {
        super(message, cause);
        this.rateLimited = rateLimited;
        this.temporary = temporary;
        this.retryAfter = retryAfter;
    }

    /** @param retryAfter the wait the provider asked for, or null when it named none */
    public static AiProviderException rateLimit(String message, Duration retryAfter, Throwable cause) {
        return new AiProviderException(message, true, false, retryAfter, cause);
    }

    /** The provider is busy, failing or too slow; another model of it may still answer. */
    public static AiProviderException unavailable(String message, Throwable cause) {
        return new AiProviderException(message, false, true, null, cause);
    }

    public boolean isTemporary() {
        return temporary;
    }

    public boolean isRateLimited() {
        return rateLimited;
    }

    public Optional<Duration> getRetryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
