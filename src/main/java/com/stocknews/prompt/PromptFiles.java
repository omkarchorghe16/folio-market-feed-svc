package com.stocknews.prompt;

import com.stocknews.ai.ResearchProperties;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * The built-in default of each prompt: the text file in the jar (or the file: location of research.*-prompt-location).
 * It is only read, never written: a prompt edited in Admin lives in the database, which is the one reference. The
 * default is what is in use until a prompt is saved, and what Delete returns to.
 */
@Component
public class PromptFiles {
    private final ResourceLoader resourceLoader;
    private final ResearchProperties researchProperties;

    public PromptFiles(ResourceLoader resourceLoader, ResearchProperties researchProperties) {
        this.resourceLoader = resourceLoader;
        this.researchProperties = researchProperties;
        for (PromptKey key : PromptKey.values()) {
            if (!resource(key).exists()) {
                throw new IllegalStateException(
                        "Prompt not found for " + key.id() + ": " + key.location(researchProperties));
            }
        }
    }

    /** The built-in default text. Read every time, so a file: location can be changed without a restart. */
    public String read(PromptKey key) {
        try {
            return resource(key).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot read the default prompt of " + key.id(), exception);
        }
    }

    private Resource resource(PromptKey key) {
        return resourceLoader.getResource(key.location(researchProperties));
    }
}
