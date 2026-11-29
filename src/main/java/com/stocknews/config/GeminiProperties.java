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
    /** Includes the model's thinking tokens. */
    private int maxOutputTokens = 16_384;
}
