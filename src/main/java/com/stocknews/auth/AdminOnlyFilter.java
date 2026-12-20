package com.stocknews.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Lets only an admin add or remove a sector, or add an industry: {@code POST /api/research/sectors},
 * {@code POST /api/research/sectors/{id}/industries} and {@code DELETE /api/research/sectors/{id}} need a valid access token
 * of an admin (401 without a valid token, 403 for anyone else). Every other call is left as it is, so the iOS app and the AI analysis calls are not affected.
 */
public class AdminOnlyFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(AdminOnlyFilter.class);
    private static final String BEARER = "Bearer ";
    private static final Pattern ADMIN_ONLY = Pattern.compile("^/api/research/sectors(/\\d+/industries)?/?$");
    private static final Pattern ADMIN_ONLY_DELETE = Pattern.compile("^/api/research/sectors/\\d+/?$");

    private final AccessTokenVerifier verifier;
    private final ObjectMapper objectMapper;

    public AdminOnlyFilter(AccessTokenVerifier verifier, ObjectMapper objectMapper) {
        this.verifier = verifier;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        boolean adminCall = ("POST".equals(request.getMethod()) && ADMIN_ONLY.matcher(path).matches())
                || ("DELETE".equals(request.getMethod()) && ADMIN_ONLY_DELETE.matcher(path).matches());
        return !adminCall;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith(BEARER)) {
            reject(request, response, HttpStatus.UNAUTHORIZED, "Sign in as an admin to add or remove a sector or add an industry");
            return;
        }
        AuthenticatedUser user;
        try {
            user = verifier.verify(header.substring(BEARER.length()).trim());
        } catch (InvalidTokenException exception) {
            reject(request, response, HttpStatus.UNAUTHORIZED, "Sign in again");
            return;
        }
        if (!user.isAdmin()) {
            reject(request, response, HttpStatus.FORBIDDEN, "Only an admin can add or remove a sector or add an industry");
            return;
        }
        chain.doFilter(request, response);
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String message) throws IOException {
        log.warn("Refused an admin-only call: {}", status.value());
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        if (status == HttpStatus.UNAUTHORIZED) {
            response.setHeader("WWW-Authenticate", "Bearer");
        }
        ProblemDetail problem = Problems.of(status, message);
        problem.setInstance(URI.create(request.getRequestURI()));
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
