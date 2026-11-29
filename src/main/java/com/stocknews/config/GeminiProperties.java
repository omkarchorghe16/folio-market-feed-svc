package com.stocknews.config;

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
    /** Asked when the model is busy, failing or too slow; blank for none. */
    private String fallbackModel = "gemini-3.5-flash-lite";
    /** After a busy or slow answer, the fallback model is asked directly for this long. */
    private int busyMinutes = 5;
    /** Includes the model's thinking tokens. */
    private int maxOutputTokens = 16_384;
}
