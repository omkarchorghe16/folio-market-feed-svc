package com.stocknews.ai;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Counts every request that leaves for an AI provider, the ones to a fallback model and second tries too, and reads what the
 * provider says about its daily limit. Counting never changes or fails the request itself.
 */
@Component
@Slf4j
public class AiUsageInterceptor implements ClientHttpRequestInterceptor {
    /** Groq: these two are requests a day (its token headers are per minute). */
    private static final String LIMIT_HEADER = "x-ratelimit-limit-requests";
    private static final String REMAINING_HEADER = "x-ratelimit-remaining-requests";
    private static final Pattern GEMINI_MODEL = Pattern.compile("/models/([^/:]+)");
    private static final int TOO_MANY_REQUESTS = 429;

    private final AiUsageService usageService;
    private final ObjectMapper objectMapper;
    private final GeminiProperties gemini;
    private final GroqProperties groq;
    private final ClaudeProperties claude;

    public AiUsageInterceptor(AiUsageService usageService, ObjectMapper objectMapper, GeminiProperties gemini,
            GroqProperties groq, ClaudeProperties claude) {
        this.usageService = usageService;
        this.objectMapper = objectMapper;
        this.gemini = gemini;
        this.groq = groq;
        this.claude = claude;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        ClientHttpResponse response;
        try {
            response = execution.execute(request, body);
        } catch (IOException exception) {
            // It may have reached the provider, so it counts.
            count(request.getURI(), body, 0, AiReportedLimit.NONE);
            throw exception;
        }
        int status = response.getStatusCode().value();
        if (status != TOO_MANY_REQUESTS) {
            count(request.getURI(), body, status, fromHeaders(response.getHeaders()));
            return response;
        }
        byte[] refusal = response.getBody().readAllBytes();
        count(request.getURI(), body, status, fromRefusal(fromHeaders(response.getHeaders()), new String(refusal, StandardCharsets.UTF_8)));
        return new ReadResponse(response, refusal);
    }

    private void count(URI uri, byte[] body, int status, AiReportedLimit reported) {
        try {
            AiProvider provider = providerOf(uri.toString());
            if (provider != null) {
                usageService.record(provider, modelOf(provider, uri, body), status, reported);
            }
        } catch (RuntimeException exception) {
            log.warn("An AI request could not be counted: exceptionType={}", exception.getClass().getSimpleName());
        }
    }

    private AiProvider providerOf(String uri) {
        if (uri.startsWith(gemini.getBaseUrl())) {
            return AiProvider.GEMINI;
        }
        if (uri.startsWith(groq.getBaseUrl())) {
            return AiProvider.GROQ;
        }
        return uri.startsWith(claude.getBaseUrl()) ? AiProvider.CLAUDE : null;
    }

    private String modelOf(AiProvider provider, URI uri, byte[] body) {
        if (provider == AiProvider.GEMINI) {
            Matcher model = GEMINI_MODEL.matcher(uri.getPath());
            return model.find() ? model.group(1) : "unknown";
        }
        return objectMapper.readTree(body).path("model").asString("unknown");
    }

    private static AiReportedLimit fromHeaders(HttpHeaders headers) {
        return new AiReportedLimit(number(headers.getFirst(LIMIT_HEADER)), number(headers.getFirst(REMAINING_HEADER)), false);
    }

    /**
     * Whether a daily limit is used up. Groq says so in its headers or, for its tokens a day, in words. Gemini names each limit
     * that was passed as a violation of a quota ("...RequestsPerDay..."), the only place where it tells the limit itself.
     */
    private AiReportedLimit fromRefusal(AiReportedLimit headers, String body) {
        if (headers.dailyLimit() != null) {
            boolean reached = Integer.valueOf(0).equals(headers.remaining()) || body.contains("per day");
            return new AiReportedLimit(headers.dailyLimit(), headers.remaining(), reached);
        }
        boolean reached = false;
        // A stream's error can come as an event or in a list.
        for (JsonNode violations : readJson(body.replaceFirst("^\\s*data:", "")).findValues("violations")) {
            for (JsonNode violation : violations) {
                String quota = violation.path("quotaId").asString("");
                if (quota.contains("RequestsPerDay")) {
                    return new AiReportedLimit(number(violation.path("quotaValue").asString("")), 0, true);
                }
                reached |= quota.contains("PerDay");
            }
        }
        return new AiReportedLimit(null, null, reached);
    }

    private JsonNode readJson(String body) {
        try {
            return objectMapper.readTree(body);
        } catch (JacksonException exception) {
            log.debug("A refusal of an AI provider was not JSON");
            return objectMapper.createObjectNode();
        }
    }

    private static Integer number(String text) {
        return text != null && text.matches("\\d{1,9}") ? Integer.valueOf(text) : null;
    }

    /** The response again after its body was read. */
    private record ReadResponse(ClientHttpResponse response, byte[] body) implements ClientHttpResponse {
        @Override
        public HttpStatusCode getStatusCode() throws IOException {
            return response.getStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return response.getStatusText();
        }

        @Override
        public HttpHeaders getHeaders() {
            return response.getHeaders();
        }

        @Override
        public InputStream getBody() {
            return new ByteArrayInputStream(body);
        }

        @Override
        public void close() {
            response.close();
        }
    }
}
