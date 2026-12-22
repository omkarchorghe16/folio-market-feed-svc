package com.stocknews.ai;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Claude API (paid, per request; an administrator switches it on). Create a Developer API key in the Claude Console
 * (https://platform.claude.com/keys). The key goes in an environment variable or application-secrets.yml, never in the code.
 */
@Component
@ConfigurationProperties(prefix = "claude")
@Data
public class ClaudeProperties {
    private String baseUrl = "https://api.anthropic.com";
    private String apiKey;
    /** The model asked until an administrator chooses another; must be one of {@link #models}. */
    private String model = "claude-sonnet-5-5";
    /** The models an administrator may choose between. */
    private List<ModelOption> models = List.of(
            new ModelOption("claude-sonnet-5-5", "Sonnet 5.5", "Best quality for analyses"),
            new ModelOption("claude-haiku-5-5", "Haiku 5.5", "Faster and cheaper, a little less thorough"));
    /** The API version header. */
    private String apiVersion = "2026-10-21";
    /** The most tokens one answer may have. */
    private int maxTokens = 16_000;
    /** Requests sent at the same time; more wait their turn. */
    private int parallelCalls = 2;

    /** A model an administrator can choose. */
    public record ModelOption(String id, String label, String note) {
    }

    public boolean isKnownModel(String id) {
        return models.stream().anyMatch(option -> option.id().equals(id));
    }
}
