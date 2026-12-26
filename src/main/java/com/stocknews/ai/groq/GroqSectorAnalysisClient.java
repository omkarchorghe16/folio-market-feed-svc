package com.stocknews.ai.groq;

import com.stocknews.ai.AiProviderSettings;
import com.stocknews.ai.AiMetrics;
import com.stocknews.ai.AiHttpErrors;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.GroqProperties;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPart;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;

/**
 * Groq chat completions with strict structured output. An editable prompt too long for the free plan is left out, and
 * Groq then answers from the fixed rules alone. Groq cannot stream structured output, so it gives no drafts.
 */
@Component
@Slf4j
public class GroqSectorAnalysisClient implements SectorAnalysisClient {
    private final RestClient restClient;
    private final AiProviderSettings settings;
    private final GroqProperties groqProperties;
    private final Semaphore calls;

    public GroqSectorAnalysisClient(@Qualifier("aiRestClient") RestClient restClient, GroqProperties groqProperties,
            AiProviderSettings settings) {
        this.settings = settings;
        this.restClient = restClient;
        this.groqProperties = groqProperties;
        this.calls = new Semaphore(groqProperties.getParallelCalls(), true);
    }

    record ChatResponse(List<Choice> choices) {
    }

    record Choice(Message message, @JsonProperty("finish_reason") String finishReason) {
    }

    record Message(String content) {
    }

    @Override
    public AiProvider provider() {
        return AiProvider.GROQ;
    }

    @Override
    public boolean isConfigured() {
        String apiKey = groqProperties.getApiKey();
        return apiKey != null && !apiKey.isBlank() && settings.isEnabled(AiProvider.GROQ);
    }

    /** The free plan's tokens a minute leave room for the core sections only. */
    @Override
    public List<SectorAnalysisPart> parts() {
        return List.of(SectorAnalysisPart.CORE);
    }

    /**
     * Asks once more, after a wait that frees the tokens of the first attempt, when the answer did not fit the schema.
     * Nothing else is retried.
     */
    @Override
    public SectorAnalysisAnswer fetchAnalysis(SectorAnalysisPrompt prompt) {
        return AiMetrics.request(AiProvider.GROQ, () -> {
            long waitStarted = System.nanoTime();
            calls.acquireUninterruptibly();
            AiMetrics.waited(AiProvider.GROQ, System.nanoTime() - waitStarted);
            try {
                return fetchRetryingOnce(prompt);
            } finally {
                calls.release();
            }
        });
    }

    private SectorAnalysisAnswer fetchRetryingOnce(SectorAnalysisPrompt prompt) {
        try {
            return requestAnalysis(prompt, groqProperties.getReasoningEffort());
        } catch (AiProviderException exception) {
            if (!exception.isInvalidAnswer()) {
                throw exception;
            }
            log.warn("Asking Groq once more: waitSeconds={} reason={}", groqProperties.getRetryDelaySeconds(),
                    exception.getMessage());
            waitBeforeRetry(exception);
            // Thinking counts against the answer's tokens, so the second try thinks as little as possible.
            return requestAnalysis(prompt, "low");
        }
    }

    private void waitBeforeRetry(AiProviderException failure) {
        try {
            Thread.sleep(Duration.ofSeconds(groqProperties.getRetryDelaySeconds()));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw failure;
        }
    }

    private SectorAnalysisAnswer requestAnalysis(SectorAnalysisPrompt prompt, String reasoningEffort) {
        URI uri = UriComponentsBuilder.fromUriString(groqProperties.getBaseUrl())
                .pathSegment("chat", "completions")
                .build()
                .toUri();
        Map<String, Object> body = Map.of(
                "model", groqProperties.getModel(),
                "messages", List.of(
                        Map.of("role", "system", "content", chooseInstructions(prompt)),
                        Map.of("role", "user", "content", prompt.request())),
                "response_format", Map.of(
                        "type", "json_schema",
                        "json_schema", Map.of("name", "sector_analysis", "strict", true, "schema", prompt.schema())),
                "max_completion_tokens", groqProperties.getMaxCompletionTokens(),
                "reasoning_effort", reasoningEffort,
                "temperature", groqProperties.getTemperature());
        try {
            String json = readText(restClient.post()
                    .uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + groqProperties.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(ChatResponse.class));
            return new SectorAnalysisAnswer(groqProperties.getModel(), json);
        } catch (RestClientException exception) {
            throw AiHttpErrors.toException("Groq", exception);
        }
    }

    private String chooseInstructions(SectorAnalysisPrompt prompt) {
        int length = prompt.ownerPrompt().length();
        if (length <= groqProperties.getMaxPromptCharacters()) {
            return prompt.instructions();
        }
        log.info("Groq gets the fixed rules only: promptCharacters={} limit={}", length,
                groqProperties.getMaxPromptCharacters());
        return prompt.rules();
    }

    private String readText(ChatResponse response) {
        if (response == null || response.choices() == null || response.choices().isEmpty()) {
            throw new AiProviderException("Groq returned no answer");
        }
        Choice choice = response.choices().get(0);
        if (!"stop".equals(choice.finishReason())) {
            throw new AiProviderException("Groq did not finish its answer");
        }
        if (choice.message() == null || choice.message().content() == null) {
            throw new AiProviderException("Groq returned no answer");
        }
        return choice.message().content();
    }
}
