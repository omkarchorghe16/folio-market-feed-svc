package com.stocknews.auth;

import com.stocknews.common.config.RequestPaths;
import tools.jackson.databind.ObjectMapper;
import com.stocknews.common.exception.Problems;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Set;

/**
 * Every call under {@code /api} needs a valid access token of folio-accounts-api (any role): 401 without one, or with one
 * that is expired, forged or from another issuer. The admin calls are checked further by {@link AdminOnlyFilter}. Left open:
 * {@code GET /api/digest/health}, which the deploy scripts read before anyone can sign in, and the CORS preflight. The
 * actuator endpoints are not under {@code /api}; the cluster's network keeps them inside.
 */
public class SignedInFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(SignedInFilter.class);
    private static final String BEARER = "Bearer ";
    private static final Set<String> OPEN_PATHS = Set.of("/api/digest/health");

    private final AccessTokenVerifier verifier;
    private final ObjectMapper objectMapper;

    public SignedInFilter(AccessTokenVerifier verifier, ObjectMapper objectMapper) {
        this.verifier = verifier;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = RequestPaths.of(request);
        return "OPTIONS".equals(request.getMethod()) || !path.startsWith("/api/") || OPEN_PATHS.contains(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith(BEARER)) {
            reject(request, response, "Sign in to use this call");
            return;
        }
        try {
            verifier.verify(header.substring(BEARER.length()).trim());
        } catch (InvalidTokenException exception) {
            reject(request, response, "Sign in again");
            return;
        }
        chain.doFilter(request, response);
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, String message) throws IOException {
        log.warn("Refused a call with no valid token");
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setHeader("WWW-Authenticate", "Bearer");
        ProblemDetail problem = Problems.of(HttpStatus.UNAUTHORIZED, message);
        problem.setInstance(URI.create(request.getRequestURI()));
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
