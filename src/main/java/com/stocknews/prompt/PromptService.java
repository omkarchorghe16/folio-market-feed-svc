package com.stocknews.prompt;

import com.stocknews.ai.GroqProperties;
import com.stocknews.common.exception.ResourceNotFoundException;
import com.stocknews.prompt.PromptDtos.Detail;
import com.stocknews.prompt.PromptDtos.Summary;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The editable AI prompts. A saved prompt lives in the database, which is the one reference; until a prompt is saved
 * the built-in default (a text file in the jar) is in use, and deleting the saved prompt returns to it. Writes are
 * synchronized so a save and a delete cannot interleave.
 */
@Service
@RequiredArgsConstructor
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
        return detail(key);
    }

    /** Removes the saved prompt, so the built-in default is in use again. */
    public synchronized Detail delete(String id) {
        PromptKey key = keyOf(id);
        AiPrompt prompt = aiPromptRepository.findByPromptKey(key.id())
                .orElseThrow(() -> new ResourceNotFoundException("No saved prompt to delete: " + id));
        aiPromptRepository.delete(prompt);
        return detail(key);
    }

    private Detail detail(PromptKey key) {
        Optional<AiPrompt> saved = aiPromptRepository.findByPromptKey(key.id());
        return new Detail(key.id(), key.title(), key.description(), text(key), saved.isPresent(),
                saved.map(AiPrompt::getUpdatedDate).orElse(null), key.placeholders(),
                groqProperties.getMaxPromptCharacters());
    }

    private static PromptKey keyOf(String id) {
        return PromptKey.fromId(id).orElseThrow(() -> new ResourceNotFoundException("Unknown prompt: " + id));
    }
}
