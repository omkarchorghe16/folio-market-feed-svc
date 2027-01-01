package com.stocknews.holdingsfile;

import com.stocknews.ai.AiApiCall;
import com.stocknews.ai.AiApiCallRepository;
import com.stocknews.ai.AiMetrics;
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderChoice;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.ResearchProperties;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.common.exception.ResearchRejectedException;
import com.stocknews.marketdata.symbols.ListedSymbolService;
import com.stocknews.marketdata.symbols.SymbolMarket;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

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
    private final List<SectorAnalysisClient> clients;
    private final AiApiCallRepository aiApiCallRepository;
    private final ResearchProperties researchProperties;
    private final Map<AiProvider, Instant> pausedUntil = new ConcurrentHashMap<>();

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
        List<String> refusals = new ArrayList<>();
        boolean limited = false;
        for (AiProvider provider : choice.providers()) {
            SectorAnalysisClient client = clients.stream().filter(each -> each.provider() == provider).findFirst().orElse(null);
            Optional<String> obstacle = findObstacle(provider, client, content);
            if (obstacle.isPresent()) {
                refusals.add(obstacle.get());
                continue;
            }
            try {
                return ask(market, type, content, client);
            } catch (AiProviderException exception) {
                if (exception.isRateLimited()) {
                    limited = true;
                    pausedUntil.put(provider, Instant.now().plus(exception.getRetryAfter()
                            .orElse(Duration.ofMinutes(researchProperties.getPauseMinutes()))));
                }
                refusals.add(provider.displayName() + ": " + exception.getMessage());
                log.warn("Holdings file failed: provider={} type={} reason={}", provider, type, exception.getMessage());
            }
        }
        throw new ResearchRejectedException(limited ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.SERVICE_UNAVAILABLE,
                String.join(". ", refusals) + ".");
    }

    private HoldingsFileResult ask(SymbolMarket market, HoldingsFileType type, HoldingsFileContent content, SectorAnalysisClient client) {
        aiApiCallRepository.save(new AiApiCall(client.provider(), Instant.now()));
        SectorAnalysisAnswer answer = AiMetrics.as("holdings-file",
                () -> client.fetchAnalysis(promptFactory.createPrompt(market, content)));
        HoldingsFileParser.Parsed parsed = parser.parse(answer.json(), listedSymbolService.findSymbols(market));
        log.info("Read a holdings file: provider={} model={} market={} type={} holdings={}", client.provider(), answer.model(),
                market, type, parsed.holdings().size());
        return new HoldingsFileResult(type, client.provider(), answer.model(), content.isPicture(), content.shortened(),
                parsed.holdings(), parsed.notes());
    }

    /** Why this provider cannot be asked now; empty when it can. */
    private Optional<String> findObstacle(AiProvider provider, SectorAnalysisClient client, HoldingsFileContent content) {
        String name = provider.displayName();
        if (client == null || !client.isConfigured()) {
            return Optional.of(name + " is switched off or has no API key");
        }
        if (content.isPicture() && !client.readsPictures()) {
            return Optional.of(name + " cannot read pictures");
        }
        if (provider == AiProvider.GROQ && content.text().length() > GROQ_MAX_TEXT) {
            return Optional.of("The file is too long for " + name);
        }
        Instant now = Instant.now();
        if (pausedUntil.getOrDefault(provider, Instant.MIN).isAfter(now)) {
            return Optional.of(name + " reached its free limit; try again in a few minutes");
        }
        long calls = aiApiCallRepository.countByProviderAndCalledAtAfter(provider, now.minus(Duration.ofDays(1)));
        return calls < researchProperties.dailyCallLimitOf(provider) ? Optional.empty()
                : Optional.of(name + " reached this app's limit of " + researchProperties.dailyCallLimitOf(provider) + " requests in 24 hours");
    }

    private String acceptedTypes() {
        List<String> names = switches.list().stream().filter(HoldingsFileSwitches.TypeSwitch::enabled)
                .map(HoldingsFileSwitches.TypeSwitch::name).toList();
        return names.isEmpty() ? "the form instead: every file type is switched off" : String.join(", ", names);
    }
}
