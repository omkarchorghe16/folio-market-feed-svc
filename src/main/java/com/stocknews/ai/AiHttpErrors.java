package com.stocknews.ai;

import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;

/** Turns a failed AI provider call into a message without any of the provider's response. */
public final class AiHttpErrors {
    private AiHttpErrors() {
    }

    public static AiProviderException toException(String providerName, RestClientException exception) {
        if (!(exception instanceof RestClientResponseException response)) {
            return new AiProviderException(providerName + " could not be reached or took too long", exception);
        }
        int status = response.getStatusCode().value();
        if (status == 429) {
            return AiProviderException.rateLimit(providerName + " free limit reached",
                    readRetryAfter(response.getResponseHeaders()), exception);
        }
        if (status == 401 || status == 403) {
            return new AiProviderException(providerName + " refused the API key (HTTP " + status + ")", exception);
        }
        return new AiProviderException(providerName + " request failed (HTTP " + status + ")", exception);
    }

    /** Null without a whole number of seconds in Retry-After. */
    private static Duration readRetryAfter(HttpHeaders headers) {
        String value = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
        return value != null && value.matches("\\d{1,6}") ? Duration.ofSeconds(Long.parseLong(value)) : null;
    }
}
