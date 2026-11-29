package com.stocknews.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.config.ResearchProperties;
import com.stocknews.model.SectorMarket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SectorAnalysisPromptFactoryTest {

    @TempDir
    private Path directory;

    private SectorAnalysisPromptFactory factoryFor(String location) {
        ResearchProperties researchProperties = new ResearchProperties();
        researchProperties.setPromptLocation(location);
        return new SectorAnalysisPromptFactory(new ObjectMapper(), new DefaultResourceLoader(), researchProperties);
    }

    @Test
    void putsTheShippedPromptAfterTheRules() {
        SectorAnalysisPrompt prompt = factoryFor(new ResearchProperties().getPromptLocation())
                .createPrompt(SectorMarket.US, "Banking", null, SectorAnalysisPart.CORE);

        assertTrue(prompt.instructions().startsWith("You are an equity research analyst."));
        assertFalse(prompt.instructions().contains("{{"));
        assertFalse(prompt.instructions().contains("[SECTOR]"));
    }

    @Test
    void fillsPlaceholdersAndReadsAChangedFileAgain() throws IOException {
        Path file = Files.writeString(directory.resolve("prompt.txt"),
                "Study {{sector}} in {{country}}, in {{currency}}. {{unknown}} costs $5 \\ share.");
        SectorAnalysisPromptFactory factory = factoryFor(file.toUri().toString());

        String first = factory.createPrompt(SectorMarket.INDIA, "A $1 {{country}}", null, SectorAnalysisPart.CORE).instructions();
        assertTrue(first.endsWith("Study A $1 {{country}} in India, in Indian rupees (crore). "
                + "{{unknown}} costs $5 \\ share."));

        Files.writeString(file, "Second version");
        assertTrue(factory.createPrompt(SectorMarket.US, "Banking", null, SectorAnalysisPart.CORE).instructions()
                .endsWith("Second version"));
    }

    @Test
    void fillsBracketedMarkers() throws IOException {
        Path file = Files.writeString(directory.resolve("prompt.txt"), "[SECTOR] in [COUNTRY/REGION], [OTHER]");

        String ownerPrompt = factoryFor(file.toUri().toString())
                .createPrompt(SectorMarket.INDIA, "Banking", null, SectorAnalysisPart.OUTLOOK).ownerPrompt();

        assertEquals("Banking in India, [OTHER]", ownerPrompt);
    }

    @Test
    void failsAtStartupWithoutThePromptFile() {
        assertThrows(IllegalStateException.class, () -> factoryFor("classpath:research/missing.txt"));
    }
}
