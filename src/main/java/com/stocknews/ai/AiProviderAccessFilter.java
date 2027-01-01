package com.stocknews.ai;

import com.stocknews.common.config.RequestPaths;
import tools.jackson.databind.ObjectMapper;
import com.stocknews.auth.AccessTokenVerifier;
import com.stocknews.auth.AuthenticatedUser;
import com.stocknews.auth.InvalidTokenException;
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

/**
 * Decides who may ask Claude. Claude is paid and for administrators only, so on the calls that start an analysis
 * {@code provider=CLAUDE} from anyone who is not an administrator is refused with 403, and from an administrator while
 * Claude is switched off too. No other choice ever asks Claude, so the services need no role. For
 * {@code GET /api/ai/providers} it only says whether the caller is an administrator (request attribute {@link #ADMIN}).
 */
public class AiProviderAccessFilter extends OncePerRequestFilter {
    /** Request attribute: Boolean, whether the token is an administrator's. */
    public static final String ADMIN = AiProviderAccessFilter.class.getName() + ".admin";
    static final String PROVIDERS_PATH = "/api/ai/providers";
    private static final Logger log = LoggerFactory.getLogger(AiProviderAccessFilter.class);
    private static final String BEARER = "Bearer ";
    private static final String PARAMETER = "provider";

    private final AccessTokenVerifier verifier;
    private final AiProviderSettings settings;
    private final ObjectMapper objectMapper;

    public AiProviderAccessFilter(AccessTokenVerifier verifier, AiProviderSettings settings, ObjectMapper objectMapper) {
        this.verifier = verifier;
        this.settings = settings;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = RequestPaths.of(request);
        boolean start = "POST".equals(request.getMethod()) && AiEndpoints.AI_POST.matcher(path).matches();
        boolean ask = "GET".equals(request.getMethod()) && PROVIDERS_PATH.equals(path);
        return !start && !ask;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean admin = isAdmin(request);
        request.setAttribute(ADMIN, admin);
        if ("GET".equals(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }
        AiProviderChoice asked = choiceOf(request.getParameter(PARAMETER));
        boolean on = settings.isClaudeEnabled();
        if (asked != null && asked.includesClaude() && !(admin && on)) {
            refuse(request, response, admin
                    ? "Claude is switched off. An admin turns it on under Admin, AI providers."
                    : "Only an admin can use Claude.");
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean isAdmin(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith(BEARER)) {
            return false;
        }
        try {
            AuthenticatedUser user = verifier.verify(header.substring(BEARER.length()).trim());
            return user.isAdmin();
        } catch (InvalidTokenException invalid) {
            return false;
        }
    }

    /** Null for a value that is not a choice: the controller answers that with its own 400. */
    private static AiProviderChoice choiceOf(String value) {
        if (value == null) {
            return AiProviderChoice.AUTO;
        }
        try {
            return AiProviderChoice.valueOf(value);
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    private void refuse(HttpServletRequest request, HttpServletResponse response, String message) throws IOException {
        log.warn("Refused a Claude request: path={}", request.getRequestURI().replaceAll("[\\r\\n\\p{Cntrl}]", "?"));
        ProblemDetail problem = Problems.of(HttpStatus.FORBIDDEN, message);
        problem.setInstance(URI.create(request.getRequestURI()));
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
