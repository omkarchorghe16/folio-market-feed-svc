package com.stocknews.ipo;

import com.stocknews.ai.ResearchProperties;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.stocknews.common.model.SectorMarket;
import com.stocknews.prompt.PromptFiles;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IpoAnalysisPromptFactoryTest {

    private static IpoAnalysisPromptFactory factory(String location) {
        ResearchProperties properties = new ResearchProperties();
        properties.setIpoPromptLocation(location);
        return new IpoAnalysisPromptFactory(JsonMapper.builderWithJackson2Defaults().build(),
                new PromptFiles(new DefaultResourceLoader(), properties)::read);
    }

    @Test
    void fillsThePlaceholdersOfTheBundledPromptFile() {
        SectorAnalysisPrompt prompt = factory("classpath:research/prompts/ipo-analysis-prompt.txt")
                .createPrompt(SectorMarket.INDIA, "Acme Pumps", "ACME", "- Price high: 66");

        assertTrue(prompt.ownerPrompt().contains("Acme Pumps (ACME) in India"));
        assertFalse(prompt.ownerPrompt().contains("{{"));
        assertTrue(prompt.request().contains("- Price high: 66"));
        assertTrue(prompt.request().contains("Indian rupees (crore)"));
        assertTrue(prompt.instructions().startsWith("You are an equity research analyst"));
        assertTrue(prompt.schema().has("properties"));
        // The owner's prompt is longer than Groq's limit on purpose: Groq then answers from the fixed rules alone.
        assertFalse(prompt.ownerPrompt().isBlank());
    }

    @Test
    void readsAFileOutsideTheJarForEveryRequest(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("ipo.txt");
        Files.writeString(file, "First version for {{company}}");
        IpoAnalysisPromptFactory factory = factory("file:" + file);
        assertTrue(factory.createPrompt(SectorMarket.US, "Acme", null, "").ownerPrompt()
                .contains("First version for Acme"));

        Files.writeString(file, "Second version for {{company}} {{symbol}}");

        assertTrue(factory.createPrompt(SectorMarket.US, "Acme", null, "").ownerPrompt()
                .contains("Second version for Acme no symbol yet"));
    }

    @Test
    void failsAtStartWhenThePromptFileIsMissing() {
        assertThrows(IllegalStateException.class, () -> factory("file:/does/not/exist.txt"));
    }
}
