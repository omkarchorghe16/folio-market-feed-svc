package com.stocknews.etf;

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
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EtfTypeAnalysisPromptFactoryTest {

    private static EtfTypeAnalysisPromptFactory factory(String location) {
        ResearchProperties properties = new ResearchProperties();
        properties.setEtfTypePromptLocation(location);
        return new EtfTypeAnalysisPromptFactory(JsonMapper.builderWithJackson2Defaults().build(),
                new PromptFiles(new DefaultResourceLoader(), properties)::read);
    }

    @Test
    void fillsThePlaceholdersOfTheBundledPromptFile() {
        SectorAnalysisPrompt prompt = factory("classpath:research/prompts/etf-type-analysis-prompt.txt")
                .createPrompt(SectorMarket.INDIA, "Nifty 50", List.of("NIFTYBEES", "BSLNIFTY"), EtfTypePart.CORE);

        assertTrue(prompt.ownerPrompt().contains("\"Nifty 50\" in India"));
        assertFalse(prompt.ownerPrompt().contains("{{"));
        assertFalse(prompt.ownerPrompt().contains("[ETF TYPE]"));
        assertTrue(prompt.request().contains("NIFTYBEES, BSLNIFTY"));
        assertTrue(prompt.request().contains("- ETF type: Nifty 50"));
        assertTrue(prompt.request().contains("Indian rupees (crore)"));
        assertTrue(prompt.instructions().startsWith("You are an ETF research analyst"));
        assertTrue(prompt.rules().contains("categoryStats"));
        assertTrue(prompt.schema().get("properties").has("etfs"));
        // The owner's prompt is longer than Groq's limit: Groq then answers from the fixed rules alone.
    }

    @Test
    void usesASmallerSchemaForTheFirstPartThanTheSecond() {
        EtfTypeAnalysisPromptFactory factory = factory("classpath:research/prompts/etf-type-analysis-prompt.txt");

        SectorAnalysisPrompt core = factory.createPrompt(SectorMarket.US, "Gold", List.of(), EtfTypePart.CORE);
        SectorAnalysisPrompt extra = factory.createPrompt(SectorMarket.US, "Gold", List.of(), EtfTypePart.EXTRA);

        assertTrue(core.schema().get("properties").has("summary"));
        assertFalse(extra.schema().get("properties").has("summary"));
        assertTrue(extra.schema().get("properties").has("costs"));
        assertTrue(core.schema().toString().length() < 3_200, "the first part must fit Groq's free plan");
        assertTrue(core.request().contains("none given"));
        assertTrue(factory.createPrompt(SectorMarket.US, "Gold", List.of(), EtfTypePart.STOCKS)
                .schema().get("properties").has("stocks"));
    }

    @Test
    void fillsTheBracketedMarkersTheOwnersPromptIsWrittenWith(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("etf.txt");
        Files.writeString(file, "Analyze the [ETF TYPE] ETF category in [COUNTRY/REGION] on [today's date]. [ETF TYPE] again.");

        String text = factory("file:" + file)
                .createPrompt(SectorMarket.US, "S&P 500", List.of("SPY"), EtfTypePart.CORE).ownerPrompt();

        assertTrue(text.startsWith("Analyze the S&P 500 ETF category in the United States on 20"));
        assertTrue(text.endsWith("S&P 500 again."));
    }

    @Test
    void showsAtMostTheFirstFortyTickersAndCountsTheRest() {
        List<String> symbols = IntStream.range(0, 45).mapToObj(index -> "T" + index).toList();

        SectorAnalysisPrompt prompt = factory("classpath:research/prompts/etf-type-analysis-prompt.txt")
                .createPrompt(SectorMarket.US, "Dividend", symbols, EtfTypePart.CORE);

        assertTrue(prompt.request().contains("T39 and 5 more"));
        assertFalse(prompt.request().contains("T40"));
    }

    @Test
    void readsAFileOutsideTheJarForEveryRequest(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("etf.txt");
        Files.writeString(file, "First version for {{type}}");
        EtfTypeAnalysisPromptFactory factory = factory("file:" + file);
        assertEquals("First version for Gold",
                factory.createPrompt(SectorMarket.US, "Gold", List.of(), EtfTypePart.CORE).ownerPrompt());

        Files.writeString(file, "Second version for {{type}} in [COUNTRY/REGION]");

        assertEquals("Second version for Gold in the United States",
                factory.createPrompt(SectorMarket.US, "Gold", List.of(), EtfTypePart.CORE).ownerPrompt());
    }

    @Test
    void failsAtStartWhenThePromptFileIsMissing() {
        assertThrows(IllegalStateException.class, () -> factory("file:/does/not/exist.txt"));
    }
}
