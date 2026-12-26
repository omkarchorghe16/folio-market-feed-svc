package com.stocknews.prompt;

import com.stocknews.ai.GroqProperties;
import com.stocknews.ai.ResearchProperties;
import com.stocknews.common.exception.ResourceNotFoundException;
import com.stocknews.prompt.PromptDtos.Detail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
class PromptServiceTest {

    private static final String KEY = "stock-analysis";
    private static final String DEFAULT = "Default {{symbol}}\n";

    @Autowired
    private AiPromptRepository aiPromptRepository;

    @TempDir
    private Path directory;

    private Path file;
    private PromptService promptService;

    @BeforeEach
    void setUp() throws IOException {
        file = directory.resolve("stock.txt");
        Files.writeString(file, DEFAULT);
        ResearchProperties researchProperties = new ResearchProperties();
        researchProperties.setStockPromptLocation("file:" + file);
        promptService = new PromptService(aiPromptRepository,
                new PromptFiles(new DefaultResourceLoader(), researchProperties), new GroqProperties());
    }

    @Test
    void untilASaveTheBuiltInDefaultIsInUse() {
        Detail detail = promptService.find(KEY);

        assertFalse(detail.saved());
        assertEquals("Default {{symbol}}", detail.content());
    }

    @Test
    void savingWritesTheDatabaseOnlyAndNeverTheFile() throws IOException {
        Detail saved = promptService.save(KEY, "First\r\nversion");
        promptService.save(KEY, "Second version");

        assertTrue(saved.saved());
        assertEquals("Second version", promptService.text(PromptKey.STOCK));
        assertEquals(1, aiPromptRepository.count());
        assertEquals(DEFAULT, Files.readString(file));
    }

    @Test
    void theSavedPromptWinsOverTheDefaultEvenWhenTheFileChanges() throws IOException {
        promptService.save(KEY, "Saved");
        Files.writeString(file, "Changed by hand");

        assertEquals("Saved", promptService.find(KEY).content());
    }

    @Test
    void deletingReturnsToTheBuiltInDefault() throws IOException {
        promptService.save(KEY, "First");

        Detail deleted = promptService.delete(KEY);

        assertFalse(deleted.saved());
        assertEquals("Default {{symbol}}", deleted.content());
        assertEquals(0, aiPromptRepository.count());
        assertEquals(DEFAULT, Files.readString(file));
    }

    @Test
    void refusesAnUnknownKeyAndADeleteWithoutASavedPrompt() {
        assertThrows(ResourceNotFoundException.class, () -> promptService.find("nope"));
        assertThrows(ResourceNotFoundException.class, () -> promptService.delete(KEY));
    }
}
