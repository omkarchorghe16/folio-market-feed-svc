package com.stocknews.ai;

import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns a failed AI provider call into a message without any of the provider's response. */
public final class AiHttpErrors {
    /** Letters and underscores only, so no other response content can reach a message or log. */
    private static final Pattern ERROR_CODE = Pattern.compile("\"(?:code|status)\"\\s*:\\s*\"([A-Za-z_]{1,60})\"");
    /** Only the family of the error, so it is read when the answer holds no code. */
    private static final Pattern ERROR_TYPE = Pattern.compile("\"type\"\\s*:\\s*\"([a-z_]{1,60}_error)\"");

    private static final String INVALID_ANSWER_CODE = "json_validate_failed";

    private AiHttpErrors() {
    }

    public static AiProviderException toException(String providerName, RestClientException exception) {
        if (!(exception instanceof RestClientResponseException response)) {
            return AiProviderException.unavailable(providerName + " could not be reached or took too long", exception);
        }
        int status = response.getStatusCode().value();
        if (status == 429) {
            return AiProviderException.rateLimit(providerName + " limit reached",
                    readRetryAfter(response.getResponseHeaders()), exception);
        }
        if (status == 401 || status == 403) {
            return new AiProviderException(providerName + " refused the API key (HTTP " + status + ")", exception);
        }
        if (status == 413) {
            return new AiProviderException(providerName + " refused the request as too large; shorten the prompt file",
                    exception);
        }
        if (status == 503) {
            return AiProviderException.unavailable(providerName + " is busy (HTTP 503); try again later", exception);
        }
        // 404: the provider has retired the model, or never had it.
        if (status >= 500 || status == 404) {
            return AiProviderException.unavailable(
                    providerName + " request failed (HTTP " + status + ")", exception);
        }
        if (hasNoCredit(response)) {
            return new AiProviderException(providerName + " has no credit left: add credit in the provider's billing page", exception);
        }
        String errorCode = readErrorCode(response.getResponseBodyAsString());
        String message = INVALID_ANSWER_CODE.equals(errorCode)
                ? providerName + " could not complete an answer in the expected format"
                : providerName + " request failed (HTTP " + status + (errorCode.isEmpty() ? "" : ", " + errorCode) + ")";
        return INVALID_ANSWER_CODE.equals(errorCode)
                ? AiProviderException.invalidAnswer(message, exception)
                : new AiProviderException(message, exception);
    }

    /** True for a 400 that says the account's prepaid balance is used up (Claude); only this fixed wording is read, never passed on. */
    public static boolean hasNoCredit(RestClientResponseException response) {
        return response.getStatusCode().value() == 400 && response.getResponseBodyAsString().contains("credit balance is too low");
    }

    /** The provider's short error code, such as json_validate_failed, to tell failures apart; else empty. */
    private static String readErrorCode(String body) {
        Matcher code = ERROR_CODE.matcher(body);
        if (code.find()) {
            return code.group(1);
        }
        Matcher type = ERROR_TYPE.matcher(body);
        return type.find() ? type.group(1) : "";
    }

    /** Null without a whole number of seconds in Retry-After. */
    private static Duration readRetryAfter(HttpHeaders headers) {
        String value = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
        return value != null && value.matches("\\d{1,6}") ? Duration.ofSeconds(Long.parseLong(value)) : null;
    }
}
