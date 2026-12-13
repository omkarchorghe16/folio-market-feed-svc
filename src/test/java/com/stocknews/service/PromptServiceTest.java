package com.stocknews.service;

import com.stocknews.config.GroqProperties;
import com.stocknews.config.ResearchProperties;
import com.stocknews.dto.PromptDtos.Detail;
import com.stocknews.dto.PromptDtos.FileStatus;
import com.stocknews.exception.ResourceNotFoundException;
import com.stocknews.prompt.PromptFiles;
import com.stocknews.prompt.PromptKey;
import com.stocknews.repository.AiPromptRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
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
    private static final String ORIGINAL = "Original {{symbol}}\n";

    @Autowired
    private AiPromptRepository aiPromptRepository;

    @TempDir
    private Path directory;

    private Path file;
    private PromptService promptService;

    @BeforeEach
    void setUp() throws IOException {
        file = directory.resolve("stock.txt");
        Files.writeString(file, ORIGINAL);
        ResearchProperties researchProperties = new ResearchProperties();
        researchProperties.setStockPromptLocation("file:" + file);
        researchProperties.setPromptSourceDirectory(directory.resolve("none").toString());
        promptService = new PromptService(aiPromptRepository,
                new PromptFiles(new DefaultResourceLoader(), researchProperties), new GroqProperties());
    }

    @Test
    void savingWritesTheDatabaseAndTheFile() throws IOException {
        Detail saved = promptService.save(KEY, "First\r\nversion");
        promptService.save(KEY, "Second version");

        assertTrue(saved.saved());
        assertEquals(FileStatus.IN_SYNC, saved.fileStatus());
        assertEquals("Second version\n", Files.readString(file));
        assertEquals("Second version", promptService.text(PromptKey.STOCK));
        assertEquals(1, aiPromptRepository.count());
    }

    @Test
    void theSavedPromptWinsOverAFileChangedByHand() throws IOException {
        promptService.save(KEY, "Saved");
        Files.writeString(file, "Changed by hand");

        assertEquals("Saved", promptService.find(KEY).content());
        assertEquals(FileStatus.DIFFERENT, promptService.find(KEY).fileStatus());
    }

    @Test
    void deletingPutsBackTheTextBeforeTheFirstSave() throws IOException {
        promptService.save(KEY, "First");
        promptService.save(KEY, "Second");

        Detail deleted = promptService.delete(KEY);

        assertFalse(deleted.saved());
        assertEquals(ORIGINAL, Files.readString(file));
        assertEquals(0, aiPromptRepository.count());
    }

    @Test
    void deletingKeepsAFileChangedByHand() throws IOException {
        promptService.save(KEY, "Saved");
        Files.writeString(file, "Changed by hand");

        Detail deleted = promptService.delete(KEY);

        assertEquals("Changed by hand", deleted.content());
        assertEquals("Changed by hand", Files.readString(file));
    }

    @Test
    void aBundledPromptWithoutSourcesIsSavedInTheDatabaseOnly() {
        Detail saved = promptService.save("ipo-analysis", "Only in the database");

        assertEquals(FileStatus.UNAVAILABLE, saved.fileStatus());
        assertEquals("Only in the database", promptService.text(PromptKey.IPO));
    }

    @Test
    void refusesAnUnknownKeyAndADeleteWithoutASavedPrompt() {
        assertThrows(ResourceNotFoundException.class, () -> promptService.find("nope"));
        assertThrows(ResourceNotFoundException.class, () -> promptService.delete(KEY));
    }
}
