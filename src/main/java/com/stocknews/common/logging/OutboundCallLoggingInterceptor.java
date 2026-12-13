package com.stocknews.common.logging;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;
import java.net.URI;
import java.util.Set;

/**
 * Logs each call to an external provider: DEBUG on success, WARN on an error status or a network failure.
 * Query strings, headers and bodies are never logged. Paths of notification services hold credentials.
 */
@Slf4j
public class OutboundCallLoggingInterceptor implements ClientHttpRequestInterceptor {
    private static final Set<String> SECRET_PATH_HOSTS = Set.of("api.telegram.org", "hooks.slack.com");

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        String target = target(request.getURI());
        long startNanos = System.nanoTime();
        try {
            ClientHttpResponse response = execution.execute(request, body);
            int status = response.getStatusCode().value();
            if (status >= 400) {
                log.warn("Provider call failed: {} {} status={} durationMs={}",
                        request.getMethod(), target, status, elapsedMillis(startNanos));
            } else {
                log.debug("Provider call: {} {} status={} durationMs={}",
                        request.getMethod(), target, status, elapsedMillis(startNanos));
            }
            return response;
        } catch (IOException exception) {
            log.warn("Provider call failed: {} {} exceptionType={} durationMs={}", request.getMethod(), target,
                    exception.getClass().getSimpleName(), elapsedMillis(startNanos));
            throw exception;
        }
    }

    static String target(URI uri) {
        String host = uri.getHost();
        if (host == null) {
            return "[unknown host]";
        }
        if (SECRET_PATH_HOSTS.contains(host)) {
            return host + "/[REDACTED]";
        }
        // A custom webhook or bot URL may carry a token in its path too.
        String path = uri.getPath().replaceAll("(?i)/(bot|services|webhooks?)(/?)[^\\s]*", "/$1$2[REDACTED]");
        return host + path;
    }

    private long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
