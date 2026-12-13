package com.stocknews.prompt;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

/** Requests and responses of the editable AI prompts. */
public final class PromptDtos {

    private PromptDtos() {
    }

    /** Where the prompt's text file stands compared with the text in use. */
    public enum FileStatus {
        /** The file holds the text in use. */
        IN_SYNC,
        /** The file was changed or could not be written; the saved text is in use. */
        DIFFERENT,
        /** No file can be edited here, as inside a container. */
        UNAVAILABLE
    }

    public record Summary(String key, String title, String description, boolean saved, LocalDateTime updatedAt) {
    }

    /**
     * @param saved                 whether the text comes from the database; otherwise it is the file's
     * @param groqCharacterLimit    a longer prompt is not sent to Groq
     */
    public record Detail(String key, String title, String description, String content, boolean saved,
            LocalDateTime updatedAt, FileStatus fileStatus, String fileName, List<String> placeholders,
            int groqCharacterLimit) {
    }

    public record SaveRequest(@NotBlank @Size(max = 100_000) String content) {
    }
}
