package com.stocknews.ai;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Google Gemini API (free tier). Create a key at https://aistudio.google.com/apikey. */
@Component
@ConfigurationProperties(prefix = "gemini")
@Data
public class GeminiProperties {
    private String baseUrl = "https://generativelanguage.googleapis.com/v1beta";
    private String apiKey;
    private String model = "gemini-3.6-flash";
    /** Asked when the model is busy, failing, too slow or at its rate limit; blank for none. */
    private String fallbackModel = "gemini-3.5-flash-lite";
    /** How long the fallback model is then asked directly, unless a rate limit names its own wait. */
    private int busyMinutes = 5;
    /** Includes the model's thinking tokens. */
    private int maxOutputTokens = 16_384;
    /** Requests sent at the same time; more wait their turn. */
    private int parallelCalls = 4;
}
