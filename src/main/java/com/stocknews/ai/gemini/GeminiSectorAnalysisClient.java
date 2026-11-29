package com.stocknews.ai.gemini;

import com.stocknews.ai.AiHttpErrors;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPart;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.stocknews.config.GeminiProperties;
import com.stocknews.model.AiProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Gemini generateContent with JSON output. When the model is busy, failing or too slow, the fallback model is asked
 * once; a rate limit or any other refusal is not retried. The key goes in a header, never in the URL.
 */
@Component
@Slf4j
public class GeminiSectorAnalysisClient implements SectorAnalysisClient {
    private static final String API_KEY_HEADER = "x-goog-api-key";

    private final RestClient restClient;
    private final GeminiProperties geminiProperties;
    private volatile Instant modelBusyUntil = Instant.MIN;

    public GeminiSectorAnalysisClient(@Qualifier("aiRestClient") RestClient restClient,
            GeminiProperties geminiProperties) {
        this.restClient = restClient;
        this.geminiProperties = geminiProperties;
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
        return apiKey != null && !apiKey.isBlank();
    }

    @Override
    public List<SectorAnalysisPart> parts() {
        return List.of(SectorAnalysisPart.values());
    }

    @Override
    public SectorAnalysisAnswer fetchAnalysis(SectorAnalysisPrompt prompt) {
        String model = geminiProperties.getModel();
        String fallbackModel = geminiProperties.getFallbackModel();
        if (fallbackModel == null || fallbackModel.isBlank() || fallbackModel.equals(model)) {
            return fetchAnalysisFrom(model, prompt);
        }
        // An analysis takes several requests; a busy model is not waited for again in each.
        if (Instant.now().isBefore(modelBusyUntil)) {
            return fetchAnalysisFrom(fallbackModel, prompt);
        }
        try {
            return fetchAnalysisFrom(model, prompt);
        } catch (AiProviderException exception) {
            if (!exception.isTemporary()) {
                throw exception;
            }
            modelBusyUntil = Instant.now().plus(Duration.ofMinutes(geminiProperties.getBusyMinutes()));
            log.warn("Trying the Gemini fallback model: model={} fallbackModel={} reason={}", model, fallbackModel,
                    exception.getMessage());
            return fetchAnalysisFrom(fallbackModel, prompt);
        }
    }

    private SectorAnalysisAnswer fetchAnalysisFrom(String model, SectorAnalysisPrompt prompt) {
        URI uri = UriComponentsBuilder.fromUriString(geminiProperties.getBaseUrl())
                .pathSegment("models", model + ":generateContent")
                .build()
                .toUri();
        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", prompt.instructions()))),
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", prompt.request())))),
                "generationConfig", Map.of(
                        "responseMimeType", MediaType.APPLICATION_JSON_VALUE,
                        "responseJsonSchema", prompt.schema(),
                        "maxOutputTokens", geminiProperties.getMaxOutputTokens()));
        try {
            String json = readText(restClient.post()
                    .uri(uri)
                    .header(API_KEY_HEADER, geminiProperties.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(GenerateResponse.class));
            return new SectorAnalysisAnswer(model, json);
        } catch (RestClientException exception) {
            throw AiHttpErrors.toException("Gemini", exception);
        }
    }

    private String readText(GenerateResponse response) {
        if (response == null || response.candidates() == null || response.candidates().isEmpty()) {
            throw new AiProviderException("Gemini returned no answer");
        }
        Candidate candidate = response.candidates().get(0);
        if (!"STOP".equals(candidate.finishReason())) {
            throw new AiProviderException("Gemini did not finish its answer");
        }
        if (candidate.content() == null || candidate.content().parts() == null) {
            throw new AiProviderException("Gemini returned no answer");
        }
        StringBuilder text = new StringBuilder();
        for (Part part : candidate.content().parts()) {
            if (part.text() != null && !Boolean.TRUE.equals(part.thought())) {
                text.append(part.text());
            }
        }
        return text.toString();
    }
}
