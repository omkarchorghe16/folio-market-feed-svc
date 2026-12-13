package com.stocknews.mutualfund;

import com.stocknews.ai.AiProviderException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.stocknews.mutualfund.MutualFundAnalysisDtos.Content;
import com.stocknews.mutualfund.MutualFundAnalysisDtos.Driver;
import com.stocknews.mutualfund.MutualFundAnalysisDtos.FundNote;
import com.stocknews.mutualfund.MutualFundAnalysisDtos.Metric;
import com.stocknews.mutualfund.MutualFundAnalysisDtos.Performance;
import com.stocknews.mutualfund.MutualFundAnalysisDtos.Risk;
import com.stocknews.mutualfund.MutualFundAnalysisDtos.Verdict;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** Checks an AI answer about a mutual fund or category before it is saved: entries without their essentials are left out. */
@Component
public class MutualFundAnalysisParser {
    private static final Set<String> EFFECTS = Set.of("TAILWIND", "HEADWIND", "NEUTRAL");
    private static final Set<String> LEVELS = Set.of("LOW", "MEDIUM", "HIGH");
    private static final Set<String> RISK_LEVELS = Set.of("LOW", "MEDIUM", "HIGH", "VERY_HIGH");

    private final ObjectReader reader;

    public MutualFundAnalysisParser(ObjectMapper objectMapper) {
        this.reader = objectMapper.reader().without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /**
     * A whole analysis: a provider's answer or a saved one.
     *
     * @throws AiProviderException when the text is not a usable analysis
     */
    public Content parse(String json) {
        Content raw;
        try {
            raw = reader.forType(Content.class).readValue(json);
        } catch (JsonProcessingException exception) {
            // The cause is dropped: Jackson messages quote the answer.
            throw new AiProviderException("The AI answer was not valid analysis data");
        }
        if (raw == null || isBlank(raw.summary())) {
            throw new AiProviderException("The AI answer had no summary");
        }
        return new Content(raw.summary(), raw.whatItIs(), metrics(raw.keyFacts()),
                keep(raw.funds(), (FundNote fund) -> !isBlank(fund.name())), raw.portfolio(),
                raw.performance() == null ? null : new Performance(raw.performance().asOf(),
                        raw.performance().summary(), metrics(raw.performance().risk())),
                keep(raw.drivers(), (Driver driver) -> !isBlank(driver.title())).stream()
                        .map(driver -> new Driver(driver.title(), orElse(driver.effect(), EFFECTS, "NEUTRAL"),
                                orElse(driver.impact(), LEVELS, "MEDIUM"), driver.detail()))
                        .toList(),
                keep(raw.risks(), (Risk risk) -> !isBlank(risk.title())).stream()
                        .map(risk -> new Risk(risk.title(), orElse(risk.level(), LEVELS, "MEDIUM"), risk.detail()))
                        .toList(),
                keep(raw.alternatives(), (FundNote fund) -> !isBlank(fund.name())), raw.suitability(),
                raw.taxation(), verdict(raw.verdict()), raw.notes());
    }

    private static Verdict verdict(Verdict raw) {
        return raw == null ? null : new Verdict(orElse(raw.attractiveness(), LEVELS, "MEDIUM"),
                orElse(raw.riskLevel(), RISK_LEVELS, "MEDIUM"), orElse(raw.cost(), LEVELS, "MEDIUM"),
                orElse(raw.opportunity(), LEVELS, "MEDIUM"), texts(raw.researchFurther()), texts(raw.avoid()),
                raw.reasoning());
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
