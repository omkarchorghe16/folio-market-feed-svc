package com.stocknews.holdingsfile;

import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderChoice;
import com.stocknews.ai.AiRequestRunner;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.common.exception.ResearchRejectedException;
import com.stocknews.marketdata.symbols.ListedSymbolService;
import com.stocknews.marketdata.symbols.SymbolMarket;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Reads the holdings out of a broker's file with AI. Neither the file, its text nor the answer is saved or logged: the person
 * checks the list in the browser, and only what they confirm goes to folio-portfolio-api. Only the request is counted, as the
 * free limits are shared with the analyses.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class HoldingsFileService {
    /** Groq's free plan allows 8,000 tokens a minute, answer included, so only a short file fits. */
    static final int GROQ_MAX_TEXT = 4_000;

    private static final int MAX_NAMES = 5;

    private final HoldingsFileSwitches switches;
    private final HoldingsFileReader reader;
    private final HoldingsFilePromptFactory promptFactory;
    private final HoldingsFileParser parser;
    private final ListedSymbolService listedSymbolService;
    private final AiRequestRunner aiRequestRunner;

    /**
     * @param ownNames the person's names, taken out of the text before it is sent
     * @throws ResearchRejectedException when the file is not accepted or readable, or no provider gave a usable list
     */
    public HoldingsFileResult analyze(SymbolMarket market, byte[] file, List<String> ownNames, AiProviderChoice choice) {
        HoldingsFileType type = HoldingsFileType.detect(file).orElseThrow(() -> new ResearchRejectedException(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE, "This kind of file cannot be read. Use " + acceptedTypes() + "."));
        if (!switches.isEnabled(type)) {
            throw new ResearchRejectedException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    type.label() + " files are switched off. Use " + acceptedTypes() + ".");
        }
        HoldingsFileContent content = reader.read(type, file, ownNames.stream().limit(MAX_NAMES).toList());
        return aiRequestRunner.ask(choice, "holdings-file", client -> findObstacle(client, content),
                client -> ask(market, type, content, client));
    }

    private HoldingsFileResult ask(SymbolMarket market, HoldingsFileType type, HoldingsFileContent content, SectorAnalysisClient client) {
        SectorAnalysisAnswer answer = client.fetchAnalysis(promptFactory.createPrompt(market, content));
        HoldingsFileParser.Parsed parsed = parser.parse(answer.json(), listedSymbolService.findSymbols(market));
        log.info("Read a holdings file: provider={} model={} market={} type={} holdings={}", client.provider(), answer.model(),
                market, type, parsed.holdings().size());
        return new HoldingsFileResult(type, client.provider(), answer.model(), content.isPicture(), content.shortened(),
                parsed.holdings(), parsed.notes());
    }

    /** Why this provider cannot read the file; empty when it can. */
    private static Optional<String> findObstacle(SectorAnalysisClient client, HoldingsFileContent content) {
        String name = client.provider().displayName();
        if (content.isPicture() && !client.readsPictures()) {
            return Optional.of(name + " cannot read pictures");
        }
        return client.provider() == AiProvider.GROQ && !content.isPicture() && content.text().length() > GROQ_MAX_TEXT
                ? Optional.of("The file is too long for " + name) : Optional.empty();
    }

    private String acceptedTypes() {
        List<String> names = switches.list().stream().filter(HoldingsFileSwitches.TypeSwitch::enabled)
                .map(HoldingsFileSwitches.TypeSwitch::name).toList();
        return names.isEmpty() ? "the form instead: every file type is switched off" : String.join(", ", names);
    }
}
