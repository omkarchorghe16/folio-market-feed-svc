package com.stocknews.research;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.stocknews.ai.AiProviderException;
import com.stocknews.dto.SectorAnalysisContent;
import com.stocknews.dto.SectorAnalysisContent.Company;
import com.stocknews.dto.SectorAnalysisContent.Development;
import com.stocknews.dto.SectorAnalysisContent.Industry;
import com.stocknews.dto.SectorAnalysisContent.KeyMetric;
import com.stocknews.dto.SectorAnalysisContent.MarketSize;
import com.stocknews.dto.SectorAnalysisContent.MarketSizePoint;
import com.stocknews.dto.SectorAnalysisContent.Point;
import com.stocknews.dto.SectorAnalysisContent.Segment;
import com.stocknews.dto.SectorAnalysisContent.Swot;
import com.stocknews.dto.SectorAnalysisContent.ValueChainStage;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** Checks an AI answer before it is saved: entries without their essential values are left out. */
@Component
public class SectorAnalysisParser {
    private static final Set<String> OUTLOOKS = Set.of("POSITIVE", "NEUTRAL", "NEGATIVE");

    private final ObjectReader reader;

    public SectorAnalysisParser(ObjectMapper objectMapper) {
        this.reader = objectMapper.readerFor(SectorAnalysisContent.class)
                .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /** @throws AiProviderException when the text is not a usable analysis */
    public SectorAnalysisContent parse(String json) {
        SectorAnalysisContent raw;
        try {
            raw = reader.readValue(json);
        } catch (JsonProcessingException exception) {
            // The cause is dropped: Jackson messages quote the answer.
            throw new AiProviderException("The AI answer was not valid analysis data");
        }
        if (raw == null || isBlank(raw.summary())) {
            throw new AiProviderException("The AI answer had no summary");
        }
        return new SectorAnalysisContent(
                raw.summary(),
                raw.businessModel(),
                keep(raw.keyMetrics(), (KeyMetric metric) -> !isBlank(metric.label()) && !isBlank(metric.value())),
                cleanMarketSize(raw.marketSize()),
                keep(raw.segments(), (Segment segment) -> !isBlank(segment.name())
                        && isBetween(segment.sharePercent(), 0, 100)),
                cleanIndustries(raw.industries()),
                keep(raw.valueChain(), (ValueChainStage stage) -> !isBlank(stage.stage())).stream()
                        .map(stage -> new ValueChainStage(stage.stage(), stage.description(),
                                cleanTexts(stage.players())))
                        .toList(),
                keep(raw.companies(), (Company company) -> !isBlank(company.name())),
                keep(raw.growthDrivers(), (Point point) -> !isBlank(point.title())),
                keep(raw.risks(), (Point point) -> !isBlank(point.title())),
                cleanSwot(raw.swot()),
                keep(raw.developments(), (Development development) -> !isBlank(development.title())));
    }

    private static MarketSize cleanMarketSize(MarketSize marketSize) {
        if (marketSize == null) {
            return new MarketSize("", List.of());
        }
        List<MarketSizePoint> points = keep(marketSize.points(),
                (MarketSizePoint point) -> point.year() != null && isBetween(point.value(), 0, Double.MAX_VALUE))
                .stream().sorted(Comparator.comparing(MarketSizePoint::year)).toList();
        return new MarketSize(marketSize.unit(), points);
    }

    private static List<Industry> cleanIndustries(List<Industry> industries) {
        return keep(industries, (Industry industry) -> !isBlank(industry.name())).stream()
                .map(industry -> new Industry(industry.name(), industry.description(), industry.growthPercent(),
                        industry.outlook() != null && OUTLOOKS.contains(industry.outlook())
                                ? industry.outlook() : "NEUTRAL"))
                .toList();
    }

    private static Swot cleanSwot(Swot swot) {
        if (swot == null) {
            return new Swot(List.of(), List.of(), List.of(), List.of());
        }
        return new Swot(cleanTexts(swot.strengths()), cleanTexts(swot.weaknesses()),
                cleanTexts(swot.opportunities()), cleanTexts(swot.threats()));
    }

    private static List<String> cleanTexts(List<String> texts) {
        return keep(texts, (String text) -> !text.isBlank());
    }

    private static <T> List<T> keep(List<T> items, Predicate<T> isUsable) {
        return items == null ? List.of() : items.stream().filter(Objects::nonNull).filter(isUsable).toList();
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static boolean isBetween(Double value, double minimum, double maximum) {
        return value != null && Double.isFinite(value) && value >= minimum && value <= maximum;
    }
}
