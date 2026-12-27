package com.stocknews.common.resilience;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.core.IntervalFunction;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.UnknownHostException;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/**
 * Protects every call to a provider with the circuit breaker of its host (of its model for Gemini) and, for a GET, one more try after a failure that
 * cannot have used the provider's quota. It must be the last interceptor of a client: a retry runs the rest of the chain
 * again, which is only the request itself.
 *
 * <p>A call fails for the circuit when it ends in a network error, a timeout or HTTP 5xx. HTTP 4xx and 429 count as a
 * working provider: quota answers are handled by each provider's own pause (reason, until when, what the page shows).
 * A GET is tried again only after a connection that could not be made (no request reached the provider) or HTTP 502,
 * 503 or 504, never after a 429 or a read timeout, and never a POST.
 */
@Slf4j
public class ProviderResilienceInterceptor implements ClientHttpRequestInterceptor {
    /** Gemini: .../models/{model}:generateContent. */
    private static final Pattern MODEL_IN_PATH = Pattern.compile("/models/([A-Za-z0-9.-]{1,60}):");

    private final ProviderResilience resilience;
    private final MeterRegistry meters;

    public ProviderResilienceInterceptor(ProviderResilience resilience, MeterRegistry meters) {
        this.resilience = resilience;
        this.meters = meters;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        String host = request.getURI().getHost();
        if (host == null) {
            return execution.execute(request, body);
        }
        CircuitBreaker breaker = resilience.breakerFor(breakerName(host, request.getURI().getPath()));
        ResilienceProperties settings = resilience.properties();
        int attempts = isRepeatable(request) ? Math.max(settings.getRetryAttempts(), 1) : 1;
        IntervalFunction wait = IntervalFunction.ofExponentialRandomBackoff(
                Math.max(settings.getRetryWaitMillis(), 1), 2.0, 0.5);
        for (int attempt = 1; ; attempt++) {
            try {
                breaker.acquirePermission();
            } catch (CallNotPermittedException refused) {
                throw new ProviderUnavailableException(host);
            }
            long start = System.nanoTime();
            ClientHttpResponse response;
            try {
                response = execution.execute(request, body);
            } catch (IOException failure) {
                breaker.onError(System.nanoTime() - start, TimeUnit.NANOSECONDS, failure);
                if (attempt < attempts && isConnectFailure(failure)) {
                    pauseBeforeRetry(host, wait.apply(attempt), "connection failed");
                    continue;
                }
                throw failure;
            }
            int status = response.getStatusCode().value();
            if (status >= 500) {
                breaker.onError(System.nanoTime() - start, TimeUnit.NANOSECONDS,
                        new IOException("HTTP " + status + " from " + host));
                if (attempt < attempts && (status == 502 || status == 503 || status == 504)) {
                    response.close();
                    pauseBeforeRetry(host, wait.apply(attempt), "HTTP " + status);
                    continue;
                }
            } else {
                breaker.onSuccess(System.nanoTime() - start, TimeUnit.NANOSECONDS);
            }
            return response;
        }
    }

    private static String breakerName(String host, String path) {
        Matcher model = MODEL_IN_PATH.matcher(path == null ? "" : path);
        return model.find() ? host + "/" + model.group(1) : host;
    }

    private static boolean isRepeatable(HttpRequest request) {
        return HttpMethod.GET.equals(request.getMethod()) || HttpMethod.HEAD.equals(request.getMethod());
    }

    /** The connection was never made, so the provider saw nothing; a timeout while connecting is not told apart from reading, so it is not retried. */
    private static boolean isConnectFailure(IOException failure) {
        return failure instanceof ConnectException || failure instanceof UnknownHostException
                || failure instanceof NoRouteToHostException;
    }

    private void pauseBeforeRetry(String host, long millis, String reason) throws IOException {
        log.warn("Trying a provider call again: host={} reason={} waitMillis={}", host, reason, millis);
        meters.counter("provider.call.retries", "host", host).increment();
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Interrupted while waiting to try " + host + " again");
        }
    }
}
