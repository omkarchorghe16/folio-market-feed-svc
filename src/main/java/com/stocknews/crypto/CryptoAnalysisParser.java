package com.stocknews.crypto;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.stocknews.ai.AiProviderException;
import com.stocknews.dto.CryptoAnalysisContent;
import com.stocknews.dto.CryptoAnalysisContent.CoinRow;
import com.stocknews.dto.CryptoAnalysisContent.Competitor;
import com.stocknews.dto.CryptoAnalysisContent.Development;
import com.stocknews.dto.CryptoAnalysisContent.Driver;
import com.stocknews.dto.CryptoAnalysisContent.Metric;
import com.stocknews.dto.CryptoAnalysisContent.Performance;
import com.stocknews.dto.CryptoAnalysisContent.Point;
import com.stocknews.dto.CryptoAnalysisContent.Return;
import com.stocknews.dto.CryptoAnalysisContent.Risk;
import com.stocknews.dto.CryptoAnalysisContent.Tokenomics;
import com.stocknews.dto.CryptoAnalysisContent.Verdict;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** Checks an AI answer about a coin or a group before it is saved: entries without their essential values are left out. */
@Component
public class CryptoAnalysisParser {
    private static final Set<String> EFFECTS = Set.of("TAILWIND", "HEADWIND", "NEUTRAL");
    private static final Set<String> LEVELS = Set.of("LOW", "MEDIUM", "HIGH");
    private static final Set<String> RISK_LEVELS = Set.of("LOW", "MEDIUM", "HIGH", "VERY_HIGH");
    private static final Set<String> MATURITY = Set.of("ESTABLISHED", "GROWING", "SPECULATIVE");

    private final ObjectReader reader;

    public CryptoAnalysisParser(ObjectMapper objectMapper) {
        this.reader = objectMapper.reader().without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /**
     * A whole analysis: a provider's answer or a saved one.
     *
     * @throws AiProviderException when the text is not a usable analysis
     */
    public CryptoAnalysisContent parse(String json) {
        CryptoAnalysisContent content = clean(read(json));
        if (isBlank(content.summary())) {
            throw new AiProviderException("The AI answer had no summary");
        }
        return content;
    }

    private CryptoAnalysisContent read(String json) {
        try {
            CryptoAnalysisContent raw = reader.forType(CryptoAnalysisContent.class).readValue(json);
            if (raw == null) {
                throw new AiProviderException("The AI answer was not valid analysis data");
            }
            return raw;
        } catch (JsonProcessingException exception) {
            // The cause is dropped: Jackson messages quote the answer.
            throw new AiProviderException("The AI answer was not valid analysis data");
        }
    }

    private static CryptoAnalysisContent clean(CryptoAnalysisContent raw) {
        return new CryptoAnalysisContent(
                raw.summary(),
                raw.whatItIs(),
                texts(raw.useCases()),
                metrics(raw.stats()),
                keep(raw.technology(), (Point point) -> !isBlank(point.title())),
                raw.tokenomics() == null ? null : new Tokenomics(raw.tokenomics().summary(), metrics(raw.tokenomics().metrics())),
                keep(raw.coins(), (CoinRow coin) -> !isBlank(coin.name()) || !isBlank(coin.symbol())),
                cleanPerformance(raw.performance()),
                keep(raw.drivers(), (Driver driver) -> !isBlank(driver.title())).stream()
                        .map(driver -> new Driver(driver.title(), orElse(driver.effect(), EFFECTS, "NEUTRAL"),
                                orElse(driver.impact(), LEVELS, "MEDIUM"), driver.detail()))
                        .toList(),
                keep(raw.risks(), (Risk risk) -> !isBlank(risk.title())).stream()
                        .map(risk -> new Risk(risk.title(), orElse(risk.level(), LEVELS, "MEDIUM"), risk.detail()))
                        .toList(),
                keep(raw.competitors(), (Competitor competitor) -> !isBlank(competitor.name())),
                keep(raw.developments(), (Development item) -> !isBlank(item.title())),
                raw.regulation(),
                raw.security(),
                cleanVerdict(raw.verdict()),
                raw.notes());
    }

    private static Performance cleanPerformance(Performance raw) {
        return raw == null ? null : new Performance(raw.asOf(),
                keep(raw.returns(), (Return item) -> !isBlank(item.period())),
                metrics(raw.risk()), raw.notes());
    }

    private static Verdict cleanVerdict(Verdict raw) {
        return raw == null ? null : new Verdict(
                orElse(raw.attractiveness(), LEVELS, "MEDIUM"), orElse(raw.riskLevel(), RISK_LEVELS, "VERY_HIGH"),
                orElse(raw.maturity(), MATURITY, "SPECULATIVE"), orElse(raw.opportunity(), LEVELS, "MEDIUM"),
                texts(raw.researchFurther()), texts(raw.avoid()), raw.reasoning());
    }

    private static List<Metric> metrics(List<Metric> raw) {
        return keep(raw, (Metric metric) -> !isBlank(metric.label()) && !isBlank(metric.value()));
    }

    private static String orElse(String value, Set<String> allowed, String fallback) {
        String normalized = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        return allowed.contains(normalized) ? normalized : fallback;
    }

    private static List<String> texts(List<String> texts) {
        return texts == null ? List.of() : texts.stream().filter(text -> !isBlank(text)).toList();
    }

    private static <T> List<T> keep(List<T> items, Predicate<T> isUsable) {
        return items == null ? List.of() : items.stream().filter(Objects::nonNull).filter(isUsable).toList();
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
