package com.stocknews.ai;

import java.time.Duration;
import java.util.Optional;

/** An AI provider gave no usable answer. The message is safe to show to the user: it holds no response content. */
public class AiProviderException extends RuntimeException {
    private final boolean rateLimited;
    private final transient Duration retryAfter;

    public AiProviderException(String message) {
        this(message, false, null, null);
    }

    public AiProviderException(String message, Throwable cause) {
        this(message, false, null, cause);
    }

    private AiProviderException(String message, boolean rateLimited, Duration retryAfter, Throwable cause) {
        super(message, cause);
        this.rateLimited = rateLimited;
        this.retryAfter = retryAfter;
    }

    /** @param retryAfter the wait the provider asked for, or null when it named none */
    public static AiProviderException rateLimit(String message, Duration retryAfter, Throwable cause) {
        return new AiProviderException(message, true, retryAfter, cause);
    }

    public boolean isRateLimited() {
        return rateLimited;
    }

    public Optional<Duration> getRetryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
