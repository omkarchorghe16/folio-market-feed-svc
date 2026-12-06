package com.stocknews.ipo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.stocknews.ai.AiProviderException;
import com.stocknews.dto.IpoAnalysisContent;
import com.stocknews.dto.IpoAnalysisContent.Highlight;
import com.stocknews.dto.IpoAnalysisContent.Peer;
import com.stocknews.dto.IpoAnalysisContent.Point;
import com.stocknews.dto.IpoAnalysisContent.Proceeds;
import com.stocknews.dto.IpoAnalysisContent.Risk;
import com.stocknews.dto.IpoAnalysisContent.Valuation;
import com.stocknews.dto.IpoAnalysisContent.Verdict;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** Checks an AI answer about an IPO before it is saved: entries without their essential values are left out. */
@Component
public class IpoAnalysisParser {
    private static final Set<String> LEVELS = Set.of("LOW", "MEDIUM", "HIGH");
    private static final Set<String> ASSESSMENTS = Set.of("ATTRACTIVE", "FAIR", "EXPENSIVE", "UNCLEAR");
    private static final Set<String> RISK_LEVELS = Set.of("LOW", "MEDIUM", "HIGH", "VERY_HIGH");

    private final ObjectReader reader;

    public IpoAnalysisParser(ObjectMapper objectMapper) {
        this.reader = objectMapper.reader().without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /** @throws AiProviderException when the text is not a usable analysis */
    public IpoAnalysisContent parse(String json) {
        IpoAnalysisContent raw;
        try {
            raw = reader.forType(IpoAnalysisContent.class).readValue(json);
        } catch (JsonProcessingException exception) {
            // The cause is dropped: Jackson messages quote the answer.
            throw new AiProviderException("The AI answer was not valid analysis data");
        }
        if (raw == null || isBlank(raw.summary())) {
            throw new AiProviderException("The AI answer had no summary");
        }
        return new IpoAnalysisContent(
                raw.summary(),
                raw.businessModel(),
                keep(raw.highlights(), (Highlight highlight) -> !isBlank(highlight.label())
                        && !isBlank(highlight.value())),
                keep(raw.useOfProceeds(), (Proceeds proceeds) -> !isBlank(proceeds.purpose())).stream()
                        .map(proceeds -> new Proceeds(proceeds.purpose(), cleanShare(proceeds.sharePercent()),
                                proceeds.detail()))
                        .toList(),
                keep(raw.strengths(), (Point point) -> !isBlank(point.title())),
                keep(raw.risks(), (Risk risk) -> !isBlank(risk.title())).stream()
                        .map(risk -> new Risk(risk.title(), orElse(risk.level(), LEVELS, "MEDIUM"), risk.detail()))
                        .toList(),
                keep(raw.peers(), (Peer peer) -> !isBlank(peer.name())),
                cleanValuation(raw.valuation()),
                cleanTexts(raw.redFlags()),
                cleanTexts(raw.checklist()),
                cleanVerdict(raw.verdict()),
                raw.notes());
    }

    private static Valuation cleanValuation(Valuation raw) {
        return raw == null ? null
                : new Valuation(orElse(raw.assessment(), ASSESSMENTS, "UNCLEAR"), raw.reasoning());
    }

    private static Verdict cleanVerdict(Verdict raw) {
        return raw == null ? null
                : new Verdict(orElse(raw.riskLevel(), RISK_LEVELS, "HIGH"), raw.suitedFor(), raw.reasoning());
    }

    /** A share outside 0 to 100 is not a share. */
    private static Double cleanShare(Double share) {
        return share != null && share >= 0 && share <= 100 ? share : null;
    }

    private static String orElse(String value, Set<String> allowed, String fallback) {
        return value != null && allowed.contains(value.trim().toUpperCase(java.util.Locale.ROOT))
                ? value.trim().toUpperCase(java.util.Locale.ROOT) : fallback;
    }

    private static List<String> cleanTexts(List<String> texts) {
        return texts == null ? List.of() : texts.stream().filter(text -> !isBlank(text)).toList();
    }

    private static <T> List<T> keep(List<T> items, Predicate<T> isUsable) {
        return items == null ? List.of() : items.stream().filter(Objects::nonNull).filter(isUsable).toList();
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
