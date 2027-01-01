package com.stocknews.ai.claude;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import com.stocknews.ai.AiAttachment;
import com.stocknews.ai.AiHttpErrors;
import com.stocknews.ai.AiMetrics;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.AiProviderSettings;
import com.stocknews.ai.ClaudeProperties;
import com.stocknews.ai.PartialJson;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPart;
import com.stocknews.ai.SectorAnalysisPrompt;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;

/**
 * Claude Messages API with JSON output that follows the analysis schema (structured outputs). It streams the answer when
 * somebody waits for its drafts. When the API refuses the schema (a 400: some schema is too complex for it), the request is
 * sent once more without it, the schema written into the instructions instead; the parser checks the answer either way.
 * The key goes in a header. The model is the one an administrator chose (AiProviderSettings). Paid per request.
 */
@Component
@Slf4j
public class ClaudeSectorAnalysisClient implements SectorAnalysisClient {
    private static final String API_KEY_HEADER = "x-api-key";
    private static final String VERSION_HEADER = "anthropic-version";
    private static final String MESSAGES_PATH = "/v1/messages";
    /** Drafts are read by polling, so more often than this is wasted work. */
    private static final Duration DRAFT_PAUSE = Duration.ofMillis(500);
    /** Schema keywords structured outputs do not accept; the parser checks these after the answer. */
    private static final Set<String> UNSUPPORTED = Set.of("minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum",
            "multipleOf", "maxItems", "uniqueItems", "minProperties", "maxProperties");

    private final RestClient restClient;
    private final ClaudeProperties properties;
    private final AiProviderSettings settings;
    private final ObjectMapper objectMapper;
    private final Semaphore calls;

    public ClaudeSectorAnalysisClient(@Qualifier("aiRestClient") RestClient restClient, ClaudeProperties properties,
            AiProviderSettings settings, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.properties = properties;
        this.settings = settings;
        this.objectMapper = objectMapper;
        this.calls = new Semaphore(properties.getParallelCalls(), true);
    }

    @Override
    public AiProvider provider() {
        return AiProvider.CLAUDE;
    }

    @Override
    public boolean isConfigured() {
        return settings.isClaudeConfigured() && settings.isEnabled(AiProvider.CLAUDE);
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
        return AiMetrics.request(AiProvider.CLAUDE, () -> {
            long waitStarted = System.nanoTime();
            calls.acquireUninterruptibly();
            AiMetrics.waited(AiProvider.CLAUDE, System.nanoTime() - waitStarted);
            try {
                return fetch(prompt);
            } finally {
                calls.release();
            }
        });
    }

    private SectorAnalysisAnswer fetch(SectorAnalysisPrompt prompt) {
        String model = settings.claudeModel();
        try {
            return new SectorAnalysisAnswer(model, ask(model, prompt, true));
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() != 400 || AiHttpErrors.hasNoCredit(exception)) {
                throw AiHttpErrors.toException("Claude", exception);
            }
            // The schema was refused (too complex or an unsupported keyword); the request is not wrong otherwise.
            log.warn("Claude refused the schema; asking again with the schema in the instructions: model={}", model);
            try {
                return new SectorAnalysisAnswer(model, ask(model, prompt, false));
            } catch (RestClientException again) {
                throw AiHttpErrors.toException("Claude", again);
            }
        } catch (RestClientException exception) {
            throw AiHttpErrors.toException("Claude", exception);
        }
    }

    /** One request; the JSON text of the answer. */
    private String ask(String model, SectorAnalysisPrompt prompt, boolean structured) {
        boolean streams = prompt.onDraft() != null;
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", model);
        body.put("max_tokens", properties.getMaxTokens());
        body.put("stream", streams);
        body.put("system", structured ? prompt.instructions() : prompt.instructions()
                + "\n\nAnswer with one JSON object only, no other text, that follows this JSON schema:\n" + prompt.schema());
        ArrayNode messages = body.putArray("messages");
        ObjectNode question = messages.addObject().put("role", "user");
        AiAttachment file = prompt.attachment();
        if (file == null) {
            question.put("content", prompt.request());
        } else {
            ArrayNode content = question.putArray("content");
            content.addObject().put("type", file.isPdf() ? "document" : "image").putObject("source")
                    .put("type", "base64").put("media_type", file.mimeType()).put("data", file.base64());
            content.addObject().put("type", "text").put("text", prompt.request());
        }
        if (structured) {
            ObjectNode format = body.putObject("output_config").putObject("format");
            format.put("type", "json_schema");
            format.set("schema", supported(prompt.schema()));
        }
        RestClient.RequestBodySpec request = restClient.post()
                .uri(properties.getBaseUrl() + MESSAGES_PATH)
                .header(API_KEY_HEADER, properties.getApiKey())
                .header(VERSION_HEADER, properties.getApiVersion())
                .contentType(MediaType.APPLICATION_JSON);
        request.body(body);
        return streams
                ? request.exchange((sent, response) -> readStream(response, prompt.onDraft()))
                : readMessage(request.retrieve().body(JsonNode.class));
    }

    /** The schema with what structured outputs reject taken out: every object closed, no numeric or array limits, oneOf as anyOf. */
    public JsonNode supported(JsonNode schema) {
        JsonNode copy = schema.deepCopy();
        clean(copy);
        return copy;
    }

    private void clean(JsonNode node) {
        if (node.isObject()) {
            ObjectNode object = (ObjectNode) node;
            UNSUPPORTED.forEach(object::remove);
            if (object.has("minItems") && object.get("minItems").asInt(0) > 1) {
                object.remove("minItems");
            }
            if (object.has("oneOf")) {
                object.set("anyOf", object.remove("oneOf"));
            }
            if (object.has("properties")) {
                object.put("additionalProperties", false);
            }
            object.forEach(this::clean);
        } else if (node.isArray()) {
            node.forEach(this::clean);
        }
    }

    /** Server-sent events: text pieces of the answer, then why the model stopped. */
    private String readStream(ClientHttpResponse response, Consumer<String> onDraft) throws IOException {
        if (response.getStatusCode().isError()) {
            throw new RestClientResponseException("Claude refused the request", response.getStatusCode(),
                    response.getStatusText(), response.getHeaders(), response.getBody().readAllBytes(),
                    StandardCharsets.UTF_8);
        }
        StringBuilder text = new StringBuilder();
        String stopReason = null;
        String lastDraft = "";
        Instant nextDraft = Instant.MIN;
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(response.getBody(), StandardCharsets.UTF_8))) {
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                if (!line.startsWith("data:")) {
                    continue;
                }
                JsonNode event = readEvent(line.substring(5));
                String type = event.path("type").asString("");
                if ("error".equals(type)) {
                    throw failure(event.path("error").path("type").asString(""));
                }
                if ("message_delta".equals(type)) {
                    stopReason = event.path("delta").path("stop_reason").asString(stopReason);
                } else if ("content_block_delta".equals(type) && "text_delta".equals(event.path("delta").path("type").asString(""))) {
                    text.append(event.path("delta").path("text").asString(""));
                    if (!Instant.now().isBefore(nextDraft)) {
                        String draft = PartialJson.complete(text.toString()).orElse("");
                        if (!draft.equals(lastDraft)) {
                            onDraft.accept(draft);
                            lastDraft = draft;
                            nextDraft = Instant.now().plus(DRAFT_PAUSE);
                        }
                    }
                }
            }
        }
        checkFinished(stopReason);
        return text.toString();
    }

    private JsonNode readEvent(String data) {
        try {
            return objectMapper.readTree(data);
        } catch (JacksonException exception) {
            // The cause is dropped: Jackson messages quote the answer.
            throw new AiProviderException("Claude sent an unreadable answer");
        }
    }

    private String readMessage(JsonNode message) {
        if (message == null || !message.path("content").isArray()) {
            throw new AiProviderException("Claude returned no answer");
        }
        checkFinished(message.path("stop_reason").asString(null));
        StringBuilder text = new StringBuilder();
        for (JsonNode block : message.path("content")) {
            if ("text".equals(block.path("type").asString(""))) {
                text.append(block.path("text").asString(""));
            }
        }
        if (text.isEmpty()) {
            throw new AiProviderException("Claude returned no answer");
        }
        return text.toString();
    }

    private static void checkFinished(String stopReason) {
        if ("refusal".equals(stopReason)) {
            throw new AiProviderException("Claude declined to answer");
        }
        if (!"end_turn".equals(stopReason)) {
            throw new AiProviderException("Claude did not finish its answer");
        }
    }

    /** An error event in the middle of a stream; only its short type reaches the message. */
    private static AiProviderException failure(String type) {
        return switch (type) {
            case "overloaded_error", "api_error" -> AiProviderException.unavailable("Claude is busy; try again later", null);
            case "rate_limit_error" -> AiProviderException.rateLimit("Claude rate limit reached", null, null);
            default -> new AiProviderException("Claude stopped the answer (" + (type.matches("[a-z_]{1,40}") ? type : "error") + ")");
        };
    }
}
