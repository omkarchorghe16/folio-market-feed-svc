package com.stocknews.ai.gemini;

import com.stocknews.ai.AiAttachment;
import com.stocknews.ai.AiProviderSettings;
import com.stocknews.ai.AiMetrics;
import com.stocknews.ai.AiHttpErrors;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.GeminiProperties;
import com.stocknews.ai.PartialJson;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPart;
import com.stocknews.ai.SectorAnalysisPrompt;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;

/**
 * Gemini generateContent with JSON output. When a model is busy, failing, too slow, retired or at its rate limit (each model
 * has its own free quota), the next of gemini.fallback-models is asked; other refusals are not retried. Only a rate limit
 * of the last model is reported, so that Gemini is paused. The key goes in a header, never in the URL.
 */
@Component
@Slf4j
public class GeminiSectorAnalysisClient implements SectorAnalysisClient {
    private static final String API_KEY_HEADER = "x-goog-api-key";
    /** Drafts are read by polling, so more often than this is wasted work. */
    private static final Duration DRAFT_PAUSE = Duration.ofMillis(500);

    private final RestClient restClient;
    private final AiProviderSettings settings;
    private final GeminiProperties geminiProperties;
    private final ObjectMapper objectMapper;
    private final Semaphore calls;
    private final Map<String, Instant> unavailableUntil = new ConcurrentHashMap<>();

    public GeminiSectorAnalysisClient(@Qualifier("aiRestClient") RestClient restClient,
            GeminiProperties geminiProperties, ObjectMapper objectMapper,
            AiProviderSettings settings) {
        this.settings = settings;
        this.restClient = restClient;
        this.geminiProperties = geminiProperties;
        this.objectMapper = objectMapper;
        this.calls = new Semaphore(geminiProperties.getParallelCalls(), true);
    }

    record GenerateResponse(List<Candidate> candidates) {
    }

    record Candidate(Content content, String finishReason) {
    }

    record Content(List<Part> parts) {
    }

    /** thought marks the model's reasoning, which is not part of the answer. */
    record Part(String text, Boolean thought) {
    }

    @Override
    public AiProvider provider() {
        return AiProvider.GEMINI;
    }

    @Override
    public boolean isConfigured() {
        String apiKey = geminiProperties.getApiKey();
        return apiKey != null && !apiKey.isBlank() && settings.isEnabled(AiProvider.GEMINI);
    }

    @Override
    public List<SectorAnalysisPart> parts() {
        return List.of(SectorAnalysisPart.values());
    }

    @Override
    public boolean readsPictures() {
        return true;
    }

    @Override
    public SectorAnalysisAnswer fetchAnalysis(SectorAnalysisPrompt prompt) {
        return AiMetrics.request(AiProvider.GEMINI, () -> {
            long waitStarted = System.nanoTime();
            calls.acquireUninterruptibly();
            AiMetrics.waited(AiProvider.GEMINI, System.nanoTime() - waitStarted);
            try {
                return fetchFromModels(prompt);
            } finally {
                calls.release();
            }
        });
    }

    private SectorAnalysisAnswer fetchFromModels(SectorAnalysisPrompt prompt) {
        List<String> models = geminiProperties.models();
        for (String model : models.subList(0, models.size() - 1)) {
            // An analysis takes several requests; an unavailable model is not asked again in each.
            if (Instant.now().isBefore(unavailableUntil.getOrDefault(model, Instant.MIN))) {
                continue;
            }
            try {
                return fetchAnalysisFrom(model, prompt);
            } catch (AiProviderException exception) {
                if (!exception.isTemporary() && !exception.isRateLimited()) {
                    throw exception;
                }
                Duration wait = exception.getRetryAfter()
                        .orElse(Duration.ofMinutes(geminiProperties.getBusyMinutes()));
                unavailableUntil.put(model, Instant.now().plus(wait));
                AiMetrics.modelFallback(AiProvider.GEMINI);
                log.warn("Trying the next Gemini model: model={} reason={}", model, exception.getMessage());
            }
        }
        return fetchAnalysisFrom(models.getLast(), prompt);
    }

    /** Streams the answer when somebody waits for its drafts, else asks for it in one piece. */
    private SectorAnalysisAnswer fetchAnalysisFrom(String model, SectorAnalysisPrompt prompt) {
        boolean streams = prompt.onDraft() != null;
        UriComponentsBuilder uri = UriComponentsBuilder.fromUriString(geminiProperties.getBaseUrl())
                .pathSegment("models", model + (streams ? ":streamGenerateContent" : ":generateContent"));
        if (streams) {
            uri.queryParam("alt", "sse");
        }
        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", prompt.instructions()))),
                "contents", List.of(Map.of("role", "user", "parts", partsOf(prompt))),
                "generationConfig", Map.of(
                        "responseMimeType", MediaType.APPLICATION_JSON_VALUE,
                        "responseJsonSchema", prompt.schema(),
                        "maxOutputTokens", geminiProperties.getMaxOutputTokens()));
        try {
            RestClient.RequestBodySpec request = restClient.post()
                    .uri(uri.build().toUri())
                    .header(API_KEY_HEADER, geminiProperties.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON);
            request.body(body);
            String json = streams
                    ? request.exchange((sent, response) -> readStream(response, prompt.onDraft()))
                    : readText(request.retrieve().body(GenerateResponse.class));
            return new SectorAnalysisAnswer(model, json);
        } catch (RestClientException exception) {
            throw AiHttpErrors.toException("Gemini", exception);
        }
    }

    private static List<Map<String, Object>> partsOf(SectorAnalysisPrompt prompt) {
        Map<String, Object> question = Map.of("text", prompt.request());
        AiAttachment file = prompt.attachment();
        return file == null ? List.of(question)
                : List.of(Map.of("inlineData", Map.of("mimeType", file.mimeType(), "data", file.base64())), question);
    }

    /** Server-sent events, each a piece of the answer; the last one says why the model stopped. */
    private String readStream(ClientHttpResponse response, Consumer<String> onDraft) throws IOException {
        if (response.getStatusCode().isError()) {
            throw new RestClientResponseException("Gemini refused the request", response.getStatusCode(),
                    response.getStatusText(), response.getHeaders(), response.getBody().readAllBytes(),
                    StandardCharsets.UTF_8);
        }
        StringBuilder text = new StringBuilder();
        String finishReason = null;
        String lastDraft = "";
        Instant nextDraft = Instant.MIN;
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(response.getBody(), StandardCharsets.UTF_8))) {
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                if (!line.startsWith("data:")) {
                    continue;
                }
                Candidate candidate = firstCandidate(readEvent(line.substring(5)));
                finishReason = candidate.finishReason();
                appendText(text, candidate);
                if (finishReason == null && !Instant.now().isBefore(nextDraft)) {
                    String draft = PartialJson.complete(text.toString()).orElse("");
                    if (!draft.equals(lastDraft)) {
                        onDraft.accept(draft);
                        lastDraft = draft;
                        nextDraft = Instant.now().plus(DRAFT_PAUSE);
                    }
                }
            }
        }
        checkFinished(finishReason);
        return text.toString();
    }

    private GenerateResponse readEvent(String data) {
        try {
            return objectMapper.readerFor(GenerateResponse.class)
                    .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .readValue(data);
        } catch (JacksonException exception) {
            // The cause is dropped: Jackson messages quote the answer.
            throw new AiProviderException("Gemini sent an unreadable answer");
        }
    }

    private String readText(GenerateResponse response) {
        Candidate candidate = firstCandidate(response);
        checkFinished(candidate.finishReason());
        if (candidate.content() == null || candidate.content().parts() == null) {
            throw new AiProviderException("Gemini returned no answer");
        }
        StringBuilder text = new StringBuilder();
        appendText(text, candidate);
        return text.toString();
    }

    private static Candidate firstCandidate(GenerateResponse response) {
        if (response == null || response.candidates() == null || response.candidates().isEmpty()) {
            throw new AiProviderException("Gemini returned no answer");
        }
        return response.candidates().get(0);
    }

    private static void checkFinished(String finishReason) {
        if (!"STOP".equals(finishReason)) {
            throw new AiProviderException("Gemini did not finish its answer");
        }
    }

    private static void appendText(StringBuilder text, Candidate candidate) {
        if (candidate.content() == null || candidate.content().parts() == null) {
            return;
        }
        for (Part part : candidate.content().parts()) {
            if (part.text() != null && !Boolean.TRUE.equals(part.thought())) {
                text.append(part.text());
            }
        }
    }
}
