package com.stocknews.stock;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.stocknews.ai.AiProviderException;
import com.stocknews.dto.StockAnalysisContent;
import com.stocknews.dto.StockAnalysisContent.Driver;
import com.stocknews.dto.StockAnalysisContent.Metric;
import com.stocknews.dto.StockAnalysisContent.Peer;
import com.stocknews.dto.StockAnalysisContent.Performance;
import com.stocknews.dto.StockAnalysisContent.Return;
import com.stocknews.dto.StockAnalysisContent.Risk;
import com.stocknews.dto.StockAnalysisContent.Verdict;
import com.stocknews.dto.StockAnalysisContent.Weight;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** Checks an AI answer about a stock before it is saved: entries without their essential values are left out. */
@Component
public class StockAnalysisParser {
    private static final Set<String> EFFECTS = Set.of("TAILWIND", "HEADWIND", "NEUTRAL");
    private static final Set<String> LEVELS = Set.of("LOW", "MEDIUM", "HIGH");
    private static final Set<String> RISK_LEVELS = Set.of("LOW", "MEDIUM", "HIGH", "VERY_HIGH");
    private static final Set<String> VALUATIONS = Set.of("CHEAP", "FAIR", "EXPENSIVE");

    private final ObjectReader reader;

    public StockAnalysisParser(ObjectMapper objectMapper) {
        this.reader = objectMapper.reader().without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /**
     * A whole analysis: a provider's answer or a saved one.
     *
     * @throws AiProviderException when the text is not a usable analysis
     */
    public StockAnalysisContent parse(String json) {
        StockAnalysisContent content = clean(read(json));
        if (isBlank(content.summary())) {
            throw new AiProviderException("The AI answer had no summary");
        }
        return content;
    }

    private StockAnalysisContent read(String json) {
        try {
            StockAnalysisContent raw = reader.forType(StockAnalysisContent.class).readValue(json);
            if (raw == null) {
                throw new AiProviderException("The AI answer was not valid analysis data");
            }
            return raw;
        } catch (JsonProcessingException exception) {
            // The cause is dropped: Jackson messages quote the answer.
            throw new AiProviderException("The AI answer was not valid analysis data");
        }
    }

    private static StockAnalysisContent clean(StockAnalysisContent raw) {
        return new StockAnalysisContent(
                raw.summary(),
                raw.business(),
                metrics(raw.keyFacts()),
                keep(raw.segments(), (Weight weight) -> !isBlank(weight.name())),
                cleanPerformance(raw.performance()),
                texts(raw.strengths()),
                texts(raw.weaknesses()),
                keep(raw.drivers(), (Driver driver) -> !isBlank(driver.title())).stream()
                        .map(driver -> new Driver(driver.title(), orElse(driver.effect(), EFFECTS, "NEUTRAL"),
                                orElse(driver.impact(), LEVELS, "MEDIUM"), driver.detail()))
                        .toList(),
                keep(raw.risks(), (Risk risk) -> !isBlank(risk.title())).stream()
                        .map(risk -> new Risk(risk.title(), orElse(risk.level(), LEVELS, "MEDIUM"), risk.detail()))
                        .toList(),
                keep(raw.peers(), (Peer peer) -> !isBlank(peer.name())),
                raw.valuation(),
                raw.outlook(),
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
                orElse(raw.attractiveness(), LEVELS, "MEDIUM"), orElse(raw.riskLevel(), RISK_LEVELS, "MEDIUM"),
                orElse(raw.valuation(), VALUATIONS, "FAIR"), orElse(raw.opportunity(), LEVELS, "MEDIUM"),
                texts(raw.researchFurther()), texts(raw.watch()), raw.reasoning());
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
