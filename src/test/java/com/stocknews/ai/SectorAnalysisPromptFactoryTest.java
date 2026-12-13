package com.stocknews.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.config.ResearchProperties;
import com.stocknews.model.SectorMarket;
import com.stocknews.prompt.PromptFiles;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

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
        return new SectorAnalysisPromptFactory(new ObjectMapper(),
                new PromptFiles(new DefaultResourceLoader(), researchProperties)::read);
    }

    @Test
    void putsTheShippedPromptAfterTheRules() {
        SectorAnalysisPrompt prompt = factoryFor(new ResearchProperties().getPromptLocation())
                .createPrompt(SectorMarket.US, sector("Banking"), SectorAnalysisPart.CORE);

        assertTrue(prompt.instructions().startsWith("You are an equity research analyst."));
        assertFalse(prompt.instructions().contains("{{"));
        assertFalse(prompt.instructions().contains("[SECTOR]"));
    }

    @Test
    void fillsPlaceholdersAndReadsAChangedFileAgain() throws IOException {
        Path file = Files.writeString(directory.resolve("prompt.txt"),
                "Study {{sector}} in {{country}}, in {{currency}}. {{unknown}} costs $5 \\ share.");
        SectorAnalysisPromptFactory factory = factoryFor(file.toUri().toString());

        String first = factory.createPrompt(SectorMarket.INDIA, sector("A $1 {{country}}"), SectorAnalysisPart.CORE).instructions();
        assertTrue(first.endsWith("Study A $1 {{country}} in India, in Indian rupees (crore). "
                + "{{unknown}} costs $5 \\ share."));

        Files.writeString(file, "Second version");
        assertTrue(factory.createPrompt(SectorMarket.US, sector("Banking"), SectorAnalysisPart.CORE).instructions()
                .endsWith("Second version"));
    }

    private static AnalysisSubject sector(String name) {
        return new AnalysisSubject(name, null, null, List.of());
    }

    @Test
    void asksASectorAnalysisToUseTheSavedIndustryNames() {
        SectorAnalysisPrompt prompt = factoryFor(new ResearchProperties().getPromptLocation()).createPrompt(
                SectorMarket.US,
                new AnalysisSubject("Semiconductors", null, null, List.of("Foundries", "Memory Chips")),
                SectorAnalysisPart.CORE);

        assertTrue(prompt.rules().contains("Foundries; Memory Chips."));
    }

    @Test
    void asksAboutOneIndustryOfASector() {
        SectorAnalysisPrompt prompt = factoryFor(new ResearchProperties().getPromptLocation()).createPrompt(
                SectorMarket.US, new AnalysisSubject("Semiconductors", "Foundries", null, List.of()),
                SectorAnalysisPart.CORE);

        assertTrue(prompt.request().contains("Industry: Foundries"));
        assertTrue(prompt.rules().contains("empty industries list"));
        assertTrue(prompt.ownerPrompt().contains("Foundries (an industry in Semiconductors)"));
    }

    @Test
    void fillsBracketedMarkers() throws IOException {
        Path file = Files.writeString(directory.resolve("prompt.txt"), "[SECTOR] in [COUNTRY/REGION], [OTHER]");

        String ownerPrompt = factoryFor(file.toUri().toString())
                .createPrompt(SectorMarket.INDIA, sector("Banking"), SectorAnalysisPart.OUTLOOK).ownerPrompt();

        assertEquals("Banking in India, [OTHER]", ownerPrompt);
    }

    @Test
    void failsAtStartupWithoutThePromptFile() {
        assertThrows(IllegalStateException.class, () -> factoryFor("classpath:research/missing.txt"));
    }
}
