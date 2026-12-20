package com.stocknews.common.ratelimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.auth.AccessTokenVerifier;
import com.stocknews.auth.AuthenticatedUser;
import com.stocknews.auth.InvalidTokenException;
import com.stocknews.common.exception.Problems;
import io.github.bucket4j.ConsumptionProbe;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limits the calls that start an AI analysis, because each one spends a free-tier quota of Gemini or Groq: per person (the
 * account of a valid access token) and per client address. Answers 429 with {@code Retry-After} and the standard problem
 * body past a limit. Reading saved analyses and everything else is not limited. A token that is missing or wrong is not an
 * error here: the caller is then limited by address only.
 */
public class AiRateLimitFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(AiRateLimitFilter.class);
    private static final String BEARER = "Bearer ";
    /** Every POST that asks a provider for a new analysis, screen or sync of AI text. */
    private static final Pattern AI_POST = Pattern.compile("^/api/(crypto/analysis"
            + "|etf-types/[^/]+/analysis"
            + "|etfs/[^/]+/analysis"
            + "|ipo/[^/]+/[^/]+/analysis"
            + "|mutual-funds/analysis"
            + "|screener"
            + "|stocks/[^/]+/analysis"
            + "|research/sectors/\\d+/analyses"
            + "|research/sectors/\\d+/industries/\\d+/analyses)/?$");

    private final RateLimitProperties properties;
    private final AccessTokenVerifier verifier;
    private final ObjectMapper objectMapper;
    private final MeterRegistry meters;
    private final RateBuckets buckets = new RateBuckets();

    public AiRateLimitFilter(RateLimitProperties properties, AccessTokenVerifier verifier, ObjectMapper objectMapper,
                             MeterRegistry meters) {
        this.properties = properties;
        this.verifier = verifier;
        this.objectMapper = objectMapper;
        this.meters = meters;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !properties.isEnabled() || !"POST".equals(request.getMethod())
                || !AI_POST.matcher(request.getRequestURI()).matches();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Long account = accountOf(request);
        if (account != null && !allowed("user", "ai:user:" + account, properties.getAiPerUserPerMinute(), request, response)) {
            return;
        }
        if (!allowed("address", "ai:address:" + ClientAddress.of(request), properties.getAiPerAddressPerMinute(), request, response)) {
            return;
        }
        chain.doFilter(request, response);
    }

    private Long accountOf(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER)) {
            return null;
        }
        try {
            AuthenticatedUser user = verifier.verify(header.substring(BEARER.length()).trim());
            return user.accountId();
        } catch (InvalidTokenException invalid) {
            return null;
        }
    }

    /** False after answering 429. */
    private boolean allowed(String scope, String key, int perMinute, HttpServletRequest request,
                            HttpServletResponse response) throws IOException {
        if (perMinute <= 0) {
            return true;
        }
        ConsumptionProbe probe = buckets.tryConsume(key, perMinute);
        meters.counter("ratelimit.requests", "group", "ai", "scope", scope,
                "result", probe.isConsumed() ? "allowed" : "rejected").increment();
        if (probe.isConsumed()) {
            return true;
        }
        long seconds = Math.max(1, Duration.ofNanos(probe.getNanosToWaitForRefill()).plusMillis(999).toSeconds());
        // The address is not logged: it is personal data, and the metric already counts the rejection.
        log.warn("Refused an AI call over the {} limit: path={} perMinute={} retryAfterSeconds={}", scope,
                request.getRequestURI().replaceAll("[\\r\\n\\p{Cntrl}]", "?"), perMinute, seconds);
        ProblemDetail problem = Problems.of(HttpStatus.TOO_MANY_REQUESTS,
                "Too many analysis requests. Try again in " + seconds + (seconds == 1 ? " second." : " seconds."));
        problem.setInstance(URI.create(request.getRequestURI()));
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
        objectMapper.writeValue(response.getOutputStream(), problem);
        return false;
    }
}
