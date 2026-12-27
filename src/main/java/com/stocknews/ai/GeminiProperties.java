package com.stocknews.ai;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Stream;

/** Google Gemini API (free tier). Create a key at https://aistudio.google.com/apikey. */
@Component
@ConfigurationProperties(prefix = "gemini")
@Data
public class GeminiProperties {
    private String baseUrl = "https://generativelanguage.googleapis.com/v1beta";
    private String apiKey;
    private String model = "gemini-3.6-flash";
    /** Asked one after another when the model is busy, failing, too slow or at its rate limit; empty for none. */
    private List<String> fallbackModels = List.of("gemini-3-flash-preview", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite");
    /** How long a model that failed is then left out, unless a rate limit names its own wait. */
    private int busyMinutes = 5;
    /** Includes the model's thinking tokens. */
    private int maxOutputTokens = 16_384;
    /** Requests sent at the same time; more wait their turn. */
    private int parallelCalls = 4;

    /** Every model in the order they are asked. */
    public List<String> models() {
        return Stream.concat(Stream.of(model), fallbackModels.stream()).filter(each -> !each.isBlank()).distinct().toList();
    }
}
