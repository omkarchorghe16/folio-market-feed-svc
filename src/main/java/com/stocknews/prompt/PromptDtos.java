package com.stocknews.prompt;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

/** Requests and responses of the editable AI prompts. */
public final class PromptDtos {

    private PromptDtos() {
    }

    public record Summary(String key, String title, String description, boolean saved, LocalDateTime updatedAt) {
    }

    /**
     * @param saved                 whether the text comes from the database; otherwise it is the built-in default
     * @param groqCharacterLimit    a longer prompt is not sent to Groq
     */
    public record Detail(String key, String title, String description, String content, boolean saved,
            LocalDateTime updatedAt, List<String> placeholders, int groqCharacterLimit) {
    }

    public record SaveRequest(@NotBlank @Size(max = 100_000) String content) {
    }
}
