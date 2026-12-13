package com.stocknews.prompt;

import com.stocknews.ai.ResearchProperties;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * The prompt text files. A prompt has a file on disk when its location is a file: URL, or when it is a bundled one and
 * the service runs beside its sources (research.prompt-source-directory). Inside a container there is only the copy in
 * the jar, which cannot be written.
 */
@Component
public class PromptFiles {
    private static final String BUNDLED_PREFIX = "classpath:research/prompts/";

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

    /** The file on disk if there is one, otherwise the bundled copy. Read every time, so hand edits apply. */
    public String read(PromptKey key) {
        try {
            Optional<Path> file = file(key);
            return file.isPresent()
                    ? Files.readString(file.get(), StandardCharsets.UTF_8)
                    : resource(key).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot read the prompt file of " + key.id(), exception);
        }
    }

    /** The file that can be edited for this prompt, or empty when there is none. */
    public Optional<Path> file(PromptKey key) {
        String location = key.location(researchProperties);
        Path path;
        if (location.startsWith("file:")) {
            path = location.startsWith("file:/")
                    ? Path.of(URI.create(location.replace(" ", "%20")))
                    : Path.of(location.substring("file:".length()));
        } else if (location.startsWith(BUNDLED_PREFIX)) {
            path = Path.of(researchProperties.getPromptSourceDirectory(), location.substring(BUNDLED_PREFIX.length()));
        } else {
            return Optional.empty();
        }
        return Files.isRegularFile(path) ? Optional.of(path) : Optional.empty();
    }

    public void write(Path file, String content) throws IOException {
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private Resource resource(PromptKey key) {
        return resourceLoader.getResource(key.location(researchProperties));
    }
}
