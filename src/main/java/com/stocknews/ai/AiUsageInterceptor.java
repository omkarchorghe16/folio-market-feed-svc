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
            count(request.getURI(), body, false, AiReportedLimit.NONE);
            throw exception;
        }
        if (response.getStatusCode().value() != TOO_MANY_REQUESTS) {
            count(request.getURI(), body, false, fromHeaders(response.getHeaders()));
            return response;
        }
        byte[] refusal = response.getBody().readAllBytes();
        AiReportedLimit reported = fromHeaders(response.getHeaders());
        count(request.getURI(), body, true, reported.dailyLimit() == null ? fromGeminiRefusal(refusal) : reported);
        return new ReadResponse(response, refusal);
    }

    private void count(URI uri, byte[] body, boolean refused, AiReportedLimit reported) {
        try {
            AiProvider provider = providerOf(uri.toString());
            if (provider != null) {
                usageService.record(provider, modelOf(provider, uri, body), refused, reported);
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
        return new AiReportedLimit(number(headers.getFirst(LIMIT_HEADER)), number(headers.getFirst(REMAINING_HEADER)));
    }

    /** Gemini names the limit only in this error, as a violation of a quota whose id holds "RequestsPerDay". */
    private AiReportedLimit fromGeminiRefusal(byte[] body) {
        try {
            for (JsonNode detail : objectMapper.readTree(body).path("error").path("details")) {
                for (JsonNode violation : detail.path("violations")) {
                    if (violation.path("quotaId").asString("").contains("RequestsPerDay")) {
                        return new AiReportedLimit(number(violation.path("quotaValue").asString("")), 0);
                    }
                }
            }
        } catch (JacksonException exception) {
            log.debug("A refusal of an AI provider was not JSON");
        }
        return AiReportedLimit.NONE;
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
