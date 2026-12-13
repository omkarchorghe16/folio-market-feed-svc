package com.stocknews.service;

import com.stocknews.config.GroqProperties;
import com.stocknews.dto.PromptDtos.Detail;
import com.stocknews.dto.PromptDtos.FileStatus;
import com.stocknews.dto.PromptDtos.Summary;
import com.stocknews.exception.ResourceNotFoundException;
import com.stocknews.model.AiPrompt;
import com.stocknews.prompt.PromptFiles;
import com.stocknews.prompt.PromptKey;
import com.stocknews.prompt.PromptTexts;
import com.stocknews.repository.AiPromptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The editable AI prompts. A saved prompt lives in the database and is also written to its text file when there is one;
 * the database wins, because a container cannot write the file. Writes are synchronized so the two stay in step.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PromptService implements PromptTexts {

    private final AiPromptRepository aiPromptRepository;
    private final PromptFiles promptFiles;
    private final GroqProperties groqProperties;

    @Override
    public String text(PromptKey key) {
        return aiPromptRepository.findByPromptKey(key.id())
                .map(AiPrompt::getContent)
                .orElseGet(() -> promptFiles.read(key))
                .strip();
    }

    public List<Summary> findAll() {
        return Arrays.stream(PromptKey.values()).map(key -> {
            Optional<AiPrompt> saved = aiPromptRepository.findByPromptKey(key.id());
            return new Summary(key.id(), key.title(), key.description(), saved.isPresent(),
                    saved.map(AiPrompt::getUpdatedDate).orElse(null));
        }).toList();
    }

    public Detail find(String id) {
        return detail(keyOf(id));
    }

    public synchronized Detail save(String id, String content) {
        PromptKey key = keyOf(id);
        String text = content.replace("\r\n", "\n").strip() + "\n";
        AiPrompt prompt = aiPromptRepository.findByPromptKey(key.id()).orElseGet(() -> {
            AiPrompt created = new AiPrompt();
            created.setPromptKey(key.id());
            created.setOriginalContent(promptFiles.read(key));
            return created;
        });
        prompt.setContent(text);
        prompt.touch(LocalDateTime.now());
        aiPromptRepository.save(prompt);
        promptFiles.file(key).ifPresent(file -> writeQuietly(key, file, text));
        return detail(key);
    }

    /**
     * Removes the saved prompt and puts the file back as it was before the first save. A file changed by hand since the
     * last save is left alone, and its text is then the one in use.
     */
    public synchronized Detail delete(String id) {
        PromptKey key = keyOf(id);
        AiPrompt prompt = aiPromptRepository.findByPromptKey(key.id())
                .orElseThrow(() -> new ResourceNotFoundException("No saved prompt to delete: " + id));
        Optional<Path> file = promptFiles.file(key)
                .filter(path -> promptFiles.read(key).strip().equals(prompt.getContent().strip()));
        aiPromptRepository.delete(prompt);
        file.ifPresent(path -> writeQuietly(key, path, prompt.getOriginalContent()));
        return detail(key);
    }

    private Detail detail(PromptKey key) {
        Optional<AiPrompt> saved = aiPromptRepository.findByPromptKey(key.id());
        Optional<Path> file = promptFiles.file(key);
        String content = text(key);
        FileStatus status = file.isEmpty() ? FileStatus.UNAVAILABLE
                : promptFiles.read(key).strip().equals(content) ? FileStatus.IN_SYNC : FileStatus.DIFFERENT;
        return new Detail(key.id(), key.title(), key.description(), content, saved.isPresent(),
                saved.map(AiPrompt::getUpdatedDate).orElse(null), status,
                file.map(path -> path.getFileName().toString()).orElse(null), key.placeholders(),
                groqProperties.getMaxPromptCharacters());
    }

    /** The database already holds the change, so a file that cannot be written is reported as DIFFERENT. */
    private void writeQuietly(PromptKey key, Path file, String content) {
        try {
            promptFiles.write(file, content);
        } catch (IOException exception) {
            log.warn("Prompt file not written: prompt={} exceptionType={}", key.id(),
                    exception.getClass().getSimpleName());
        }
    }

    private static PromptKey keyOf(String id) {
        return PromptKey.fromId(id).orElseThrow(() -> new ResourceNotFoundException("Unknown prompt: " + id));
    }
}
