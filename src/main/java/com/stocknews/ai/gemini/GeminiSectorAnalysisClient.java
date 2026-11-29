package com.stocknews.ai.gemini;

import com.stocknews.ai.AiHttpErrors;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.stocknews.config.GeminiProperties;
import com.stocknews.model.AiProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.Map;

/** Gemini generateContent with JSON output. The key goes in a header, never in the URL. */
@Component
public class GeminiSectorAnalysisClient implements SectorAnalysisClient {
    private static final String API_KEY_HEADER = "x-goog-api-key";

    private final RestClient restClient;
    private final GeminiProperties geminiProperties;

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
    public String model() {
        return geminiProperties.getModel();
    }

    @Override
    public String fetchAnalysis(SectorAnalysisPrompt prompt) {
        URI uri = UriComponentsBuilder.fromUriString(geminiProperties.getBaseUrl())
                .pathSegment("models", geminiProperties.getModel() + ":generateContent")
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
            return readText(restClient.post()
                    .uri(uri)
                    .header(API_KEY_HEADER, geminiProperties.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(GenerateResponse.class));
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
