package com.stocknews.ai;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Groq API (free plan). Create a key at https://console.groq.com/keys. */
@Component
@ConfigurationProperties(prefix = "groq")
@Data
public class GroqProperties {
    private String baseUrl = "https://api.groq.com/openai/v1";
    private String apiKey;
    /** Must support strict structured output. */
    private String model = "openai/gpt-oss-120b";
    /** The free plan allows 8,000 tokens a minute, prompt included. */
    private int maxCompletionTokens = 6_000;
    private String reasoningEffort = "medium";
    /** Kept low: answers are factual and must follow the schema. */
    private double temperature = 0.2;
    /** A longer prompt file would exceed the free tokens a minute, so Groq then gets the fixed rules only. */
    private int maxPromptCharacters = 2_500;
    /** Wait before the one retry of an answer that did not fit the schema. */
    private int retryDelaySeconds = 60;
    /** Requests sent at the same time; the free tokens a minute leave room for one. */
    private int parallelCalls = 1;
}
