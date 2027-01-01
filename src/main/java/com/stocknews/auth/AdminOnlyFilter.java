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
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Lets only an admin make the admin calls: add or remove a sector or add an industry ({@code POST /api/research/sectors},
 * {@code POST /api/research/sectors/{id}/industries}, {@code DELETE /api/research/sectors/{id}}), read or change an AI prompt
 * (every call under {@code /api/prompts}), switch a scheduled job ({@code /api/jobs}), and start a job ({@code POST /api/digest/run}, {@code POST /api/india/nse/sync},
 * {@code POST /api/us/nasdaq/sync}, {@code POST /api/mutual-funds/sync}). They need a valid access token of an admin (401
 * without a valid token, 403 for anyone else). Every other call is left as it is: the readers, the status checks (the deploy
 * scripts read {@code GET /api/digest/health}) and the AI analysis calls of every signed-in person.
 */
public class AdminOnlyFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(AdminOnlyFilter.class);
    private static final String BEARER = "Bearer ";
    private static final Pattern ADMIN_ONLY = Pattern.compile("^/api/research/sectors(/\\d+/industries)?/?$");
    private static final Pattern ADMIN_ONLY_DELETE = Pattern.compile("^/api/research/sectors/\\d+/?$");
    private static final String PROMPTS = "/api/prompts";
    /** The administrator's switch and model choice for Claude, any method. */
    private static final String CLAUDE_SETTINGS = "/api/ai/providers/claude";
    /** The administrator's on and off switches of the AI providers, and each one below it, any method. */
    private static final String PROVIDER_SWITCHES = "/api/ai/providers/switches";
    /** The switch of each file type that an import of holdings accepts (PUT); everyone may read them. */
    private static final String HOLDINGS_FILE_TYPES = "/api/ai/holdings-files/types/";
    /** How much of the providers' daily limits is used. */
    private static final String PROVIDER_USAGE = "/api/ai/providers/usage";
    /** What a provider returned, for the administrator to check the pages against. */
    private static final String RAW_ANSWERS = "/api/ai/raw";
    /** The switches of the scheduled jobs, any method. */
    private static final String JOBS = "/api/jobs";
    private static final Pattern JOB_START = Pattern.compile("^/api/(digest/run|india/nse/sync|us/nasdaq/sync|mutual-funds/sync)/?$");

    private final AccessTokenVerifier verifier;
    private final ObjectMapper objectMapper;

    public AdminOnlyFilter(AccessTokenVerifier verifier, ObjectMapper objectMapper) {
        this.verifier = verifier;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = RequestPaths.of(request);
        boolean adminCall = ("POST".equals(request.getMethod()) && ADMIN_ONLY.matcher(path).matches())
                || ("DELETE".equals(request.getMethod()) && ADMIN_ONLY_DELETE.matcher(path).matches())
                || isPromptsPath(path)
                || CLAUDE_SETTINGS.equals(path)
                || path.equals(PROVIDER_SWITCHES) || path.startsWith(PROVIDER_SWITCHES + "/")
                || path.startsWith(HOLDINGS_FILE_TYPES)
                || PROVIDER_USAGE.equals(path)
                || RAW_ANSWERS.equals(path)
                || path.equals(JOBS) || path.startsWith(JOBS + "/")
                || ("POST".equals(request.getMethod()) && JOB_START.matcher(path).matches());
        return !adminCall;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith(BEARER)) {
            reject(request, response, HttpStatus.UNAUTHORIZED, "Sign in as an admin to use this call");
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
            reject(request, response, HttpStatus.FORBIDDEN, "Only an admin can use this call");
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

    /** /api/prompts and /api/prompts/{name}, each with an optional trailing slash (checked by hand, not by a regular expression). */
    static boolean isPromptsPath(String path) {
        if (!path.startsWith(PROMPTS)) {
            return false;
        }
        String rest = path.substring(PROMPTS.length());
        if (rest.isEmpty() || rest.equals("/")) {
            return true;
        }
        if (rest.charAt(0) != '/') {
            return false;
        }
        String name = rest.substring(1);
        if (name.endsWith("/")) {
            name = name.substring(0, name.length() - 1);
        }
        return !name.isEmpty() && name.indexOf('/') < 0;
    }
}
