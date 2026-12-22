package com.stocknews.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.auth.AccessTokenVerifier;
import com.stocknews.auth.AuthenticatedUser;
import com.stocknews.auth.InvalidTokenException;
import com.stocknews.common.exception.Problems;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Decides who may ask Claude. Claude is paid and for administrators only, so on the calls that start an analysis:
 * <ul>
 *   <li>{@code provider=CLAUDE} (or CLAUDE_FIRST) from anyone who is not an administrator is refused with 403, and from an
 *       administrator while Claude is switched off too;</li>
 *   <li>{@code provider=AUTO} (or none) from an administrator becomes CLAUDE_FIRST while Claude is on and has a key, so Claude
 *       is tried first and Gemini then Groq after it; for everyone else AUTO is unchanged.</li>
 * </ul>
 * The services therefore need no role. For {@code GET /api/ai/providers} it only says whether the caller is an administrator
 * (request attribute {@link #ADMIN}).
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
        String path = request.getRequestURI();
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
        if ((asked == AiProviderChoice.AUTO || request.getParameter(PARAMETER) == null) && admin && on
                && settings.isClaudeConfigured()) {
            chain.doFilter(new WithProvider(request, AiProviderChoice.CLAUDE_FIRST.name()), response);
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

    /** The same request with another value for the provider parameter. */
    private static final class WithProvider extends HttpServletRequestWrapper {
        private final String provider;

        private WithProvider(HttpServletRequest request, String provider) {
            super(request);
            this.provider = provider;
        }

        @Override
        public String getParameter(String name) {
            return PARAMETER.equals(name) ? provider : super.getParameter(name);
        }

        @Override
        public String[] getParameterValues(String name) {
            return PARAMETER.equals(name) ? new String[] {provider} : super.getParameterValues(name);
        }

        @Override
        public Map<String, String[]> getParameterMap() {
            Map<String, String[]> map = new LinkedHashMap<>(super.getParameterMap());
            map.put(PARAMETER, new String[] {provider});
            return Collections.unmodifiableMap(map);
        }

        @Override
        public Enumeration<String> getParameterNames() {
            return Collections.enumeration(getParameterMap().keySet());
        }
    }
}
