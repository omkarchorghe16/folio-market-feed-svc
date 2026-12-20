package com.stocknews.common.logging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.common.exception.Problems;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Answers 400 to a request whose path or parameters contain a line break. Many log lines carry a symbol or another value
 * the caller chose, and a line break in it would let the caller write a fake log line (log forging). A real caller never
 * sends one, so refusing the request at the door covers every log line at once without changing the multi-line stack
 * traces that are logged on purpose. JSON bodies are not checked here. Runs right after {@link RequestLoggingFilter}, so
 * the refusal has a request ID and is logged with its status; the offending value is not logged.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class ControlCharacterFilter extends OncePerRequestFilter {
    /** A raw CR or LF, or the percent-encoded form that is still in the URI before Spring decodes it. */
    private static final Pattern LINE_BREAK = Pattern.compile("[\\r\\n]|%0[dD]|%0[aA]");

    private final ObjectMapper objectMapper;

    public ControlCharacterFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Kubernetes probes these every few seconds.
        return request.getRequestURI().startsWith("/actuator");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (hasLineBreak(request)) {
            ProblemDetail problem = Problems.of(HttpStatus.BAD_REQUEST, "The request contains a line break.");
            problem.setInstance(URI.create("/error/line-break"));
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            objectMapper.writeValue(response.getOutputStream(), problem);
            return;
        }
        chain.doFilter(request, response);
    }

    private static boolean hasLineBreak(HttpServletRequest request) {
        if (LINE_BREAK.matcher(request.getRequestURI()).find()) {
            return true;
        }
        for (Map.Entry<String, String[]> parameter : request.getParameterMap().entrySet()) {
            if (LINE_BREAK.matcher(parameter.getKey()).find()) {
                return true;
            }
            for (String value : parameter.getValue()) {
                if (LINE_BREAK.matcher(value).find()) {
                    return true;
                }
            }
        }
        return false;
    }
}
