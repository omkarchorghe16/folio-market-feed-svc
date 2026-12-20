package com.stocknews.common.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Gives each request an ID (returned in the X-Request-ID header and added to every log line of the request)
 * and logs one line with method, path, status and duration: INFO, WARN for 4xx, ERROR with the redacted stack
 * trace for 5xx. Query strings, headers and bodies are never logged.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@Slf4j
public class RequestLoggingFilter extends OncePerRequestFilter {
    static final String REQUEST_ID_KEY = "requestId";
    static final String REQUEST_ID_HEADER = "X-Request-ID";
    static final String EXCEPTION_ATTRIBUTE = RequestLoggingFilter.class.getName() + ".exception";

    private static final Pattern SAFE_REQUEST_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Kubernetes probes these every few seconds.
        return request.getRequestURI().startsWith("/actuator");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String requestId = requestId(request);
        MDC.put(REQUEST_ID_KEY, requestId);
        response.setHeader(REQUEST_ID_HEADER, requestId);
        long startNanos = System.nanoTime();
        try {
            filterChain.doFilter(request, response);
            logResult(request, response.getStatus(), startNanos,
                    (Throwable) request.getAttribute(EXCEPTION_ATTRIBUTE));
        } catch (ServletException | RuntimeException exception) {
            // Nothing handled it. Log it here, with the request ID, and answer with the usual 500 error body.
            logResult(request, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, startNanos, exception);
            if (response.isCommitted()) {
                return;
            }
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        } finally {
            MDC.remove(REQUEST_ID_KEY);
        }
    }

    static String newId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    private String requestId(HttpServletRequest request) {
        String received = request.getHeader(REQUEST_ID_HEADER);
        if (received != null && SAFE_REQUEST_ID.matcher(received).matches()) {
            return received;
        }
        return newId();
    }

    private void logResult(HttpServletRequest request, int status, long startNanos, Throwable exception) {
        long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000;
        String method = request.getMethod();
        String path = sanitize(request.getRequestURI());
        String error = describe(exception);
        if (status >= 500) {
            String stackTrace = exception == null ? "" : "\n" + ExceptionLog.stackTrace(exception);
            log.error("Request failed: {} {} status={} durationMs={} error={}{}",
                    method, path, status, elapsedMillis, error, stackTrace);
        } else if (status >= 400) {
            log.warn("Request rejected: {} {} status={} durationMs={} error={}",
                    method, path, status, elapsedMillis, error);
        } else {
            log.info("Request completed: {} {} status={} durationMs={}", method, path, status, elapsedMillis);
        }
    }

    /** The exception type, plus the reason this application gave when it chose the status. */
    private String describe(Throwable exception) {
        if (exception == null) {
            return "none";
        }
        String type = exception.getClass().getSimpleName();
        if (exception instanceof ResponseStatusException statusException) {
            String reason = statusException.getReason();
            if (reason != null) {
                return type + " (" + sanitize(reason) + ")";
            }
        }
        return type;
    }

    private String sanitize(String value) {
        return value.replaceAll("[\\r\\n\\p{Cntrl}]", "?");
    }
}
