package com.stocknews.research;

import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.AnalysisSection;
import com.stocknews.ai.AnalysisSections;
import com.stocknews.ai.StockRow;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.stocknews.research.SectorAnalysisContent.Company;
import com.stocknews.research.SectorAnalysisContent.Development;
import com.stocknews.research.SectorAnalysisContent.Industry;
import com.stocknews.research.SectorAnalysisContent.KeyMetric;
import com.stocknews.research.SectorAnalysisContent.MarketSize;
import com.stocknews.research.SectorAnalysisContent.MarketSizePoint;
import com.stocknews.research.SectorAnalysisContent.Point;
import com.stocknews.research.SectorAnalysisContent.Segment;
import com.stocknews.research.SectorAnalysisContent.Swot;
import com.stocknews.research.SectorAnalysisContent.ValueChainStage;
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

    private static final Set<String> LEVELS = Set.of("LOW", "MEDIUM", "HIGH");
    private static final Set<String> FORCES =
            Set.of("ENTRY_BARRIERS", "SUPPLIER_POWER", "BUYER_POWER", "SUBSTITUTES", "RIVALRY");
    private static final Set<String> POSITIONS = Set.of("LEADER", "CHALLENGER", "NICHE", "EMERGING");
    private static final Set<String> STAGES = Set.of("EMERGING", "GROWING", "MATURE", "DECLINING");
    private static final Set<String> NATURES = Set.of("CYCLICAL", "SECULAR", "DEFENSIVE");
    private static final Set<String> DIRECTIONS = Set.of("TAILWIND", "HEADWIND");
    private static final Set<String> EFFECTS = Set.of("TAILWIND", "HEADWIND", "MIXED");
    private static final Set<String> BUCKETS = Set.of("EARNING_NOW", "IN_DEVELOPMENT", "SPECULATIVE");
    private static final Set<String> CYCLE_POSITIONS = Set.of("EARLY", "MID", "LATE", "UNCLEAR");

    private final ObjectReader reader;

    public SectorAnalysisParser(ObjectMapper objectMapper) {
        this.reader = objectMapper.reader().without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /** @throws AiProviderException when the text is not a usable analysis */
    public SectorAnalysisContent parse(String json) {
        SectorAnalysisContent raw = read(json, SectorAnalysisContent.class);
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
                keep(raw.developments(), (Development development) -> !isBlank(development.title())),
                cleanCompetition(raw.competition()),
                cleanOutlook(raw.outlook()),
                StockRow.clean(raw.stocks()),
                AnalysisSections.clean(raw.sections()),
                AnalysisSections.cleanNews(raw.news()));
    }

    /** @throws AiProviderException when the text holds no usable competition section */
    public SectorCompetition parseCompetition(String json) {
        SectorCompetition competition = cleanCompetition(read(json, SectorCompetition.class));
        if (competition == null) {
            throw new AiProviderException("The AI answer had no competition data");
        }
        return competition;
    }

    /** @throws AiProviderException when the text holds no usable outlook section */
    public SectorOutlook parseOutlook(String json) {
        SectorOutlook outlook = cleanOutlook(read(json, SectorOutlook.class));
        if (outlook == null) {
            throw new AiProviderException("The AI answer had no outlook data");
        }
        return outlook;
    }

    /** @throws AiProviderException when the text names no stock */
    public List<StockRow> parseStocks(String json) {
        List<StockRow> stocks = StockRow.clean(read(json, Stocks.class).stocks());
        if (stocks.isEmpty()) {
            throw new AiProviderException("The AI answer had no stocks");
        }
        return stocks;
    }

    /** The parts the editable prompt asked for; an answer with none is a failed part, not an empty analysis. */
    public List<AnalysisSection> parseSections(String json) {
        List<AnalysisSection> sections = AnalysisSections.clean(read(json, Sections.class).sections());
        if (sections.isEmpty()) {
            throw new AiProviderException("The AI answer had no sections");
        }
        return sections;
    }

    private record Sections(List<AnalysisSection> sections) {
    }

    private record Stocks(List<StockRow> stocks) {
    }

    private <T> T read(String json, Class<T> type) {
        try {
            return reader.forType(type).readValue(json);
        } catch (JsonProcessingException exception) {
            // The cause is dropped: Jackson messages quote the answer.
            throw new AiProviderException("The AI answer was not valid analysis data");
        }
    }

    /** Null when nothing usable is left. */
    private static SectorCompetition cleanCompetition(SectorCompetition raw) {
        if (raw == null) {
            return null;
        }
        SectorCompetition clean = new SectorCompetition(
                keep(raw.countries(), (SectorCompetition.Country country) -> !isBlank(country.country())).stream()
                        .map(country -> new SectorCompetition.Country(country.country(),
                                cleanShare(country.sharePercent()), country.strengths(),
                                cleanTexts(country.companies()), country.tradePosition()))
                        .toList(),
                keep(raw.resourceControl(),
                        (SectorCompetition.ResourceControl control) -> !isBlank(control.resource())),
                raw.globalComparison(),
                raw.concentration(),
                keep(raw.fiveForces(), (SectorCompetition.Force force) -> isOneOf(force.force(), FORCES)
                        && isOneOf(force.rating(), LEVELS)),
                keep(raw.competitors(), (SectorCompetition.Competitor competitor) -> !isBlank(competitor.name()))
                        .stream()
                        .map(competitor -> new SectorCompetition.Competitor(competitor.name(), competitor.symbol(),
                                orElse(competitor.position(), POSITIONS, null),
                                cleanShare(competitor.marketSharePercent()), competitor.businessModel(),
                                competitor.advantage(), competitor.positive(), competitor.negative()))
                        .toList(),
                keep(raw.profitability(), (SectorCompetition.Profitability range) -> !isBlank(range.metric())
                        && !isBlank(range.typicalRange())),
                keep(raw.costStructure(), (SectorCompetition.Cost cost) -> !isBlank(cost.item())
                        && isBetween(cost.sharePercent(), 0, 100)),
                raw.pricingPower());
        boolean isEmpty = clean.countries().isEmpty() && clean.fiveForces().isEmpty()
                && clean.competitors().isEmpty() && clean.profitability().isEmpty()
                && clean.costStructure().isEmpty();
        return isEmpty ? null : clean;
    }

    /** Null when nothing usable is left. */
    private static SectorOutlook cleanOutlook(SectorOutlook raw) {
        if (raw == null) {
            return null;
        }
        SectorOutlook.LifeCycle lifeCycle = raw.lifeCycle() != null && isOneOf(raw.lifeCycle().stage(), STAGES)
                ? new SectorOutlook.LifeCycle(raw.lifeCycle().stage(),
                        orElse(raw.lifeCycle().nature(), NATURES, null), raw.lifeCycle().reason())
                : null;
        SectorOutlook.CyclePosition cyclePosition =
                raw.cyclePosition() != null && isOneOf(raw.cyclePosition().position(), CYCLE_POSITIONS)
                        ? raw.cyclePosition() : null;
        SectorOutlook.Verdict verdict = raw.verdict() != null
                && isOneOf(raw.verdict().attractiveness(), LEVELS)
                && isOneOf(raw.verdict().competitiveIntensity(), LEVELS)
                && isOneOf(raw.verdict().longTermOpportunity(), LEVELS) ? raw.verdict() : null;
        SectorOutlook clean = new SectorOutlook(
                lifeCycle,
                keep(raw.demandDrivers(), (SectorOutlook.DemandDriver driver) -> !isBlank(driver.driver())
                        && isOneOf(driver.direction(), DIRECTIONS) && isOneOf(driver.impact(), LEVELS)),
                keep(raw.regulation(), (SectorOutlook.Regulation rule) -> !isBlank(rule.topic())).stream()
                        .map(rule -> new SectorOutlook.Regulation(rule.topic(),
                                orElse(rule.effect(), EFFECTS, "MIXED"), rule.detail()))
                        .toList(),
                cleanTexts(raw.regulators()),
                keep(raw.opportunities(), (SectorOutlook.Opportunity opportunity) ->
                        !isBlank(opportunity.title()) && isOneOf(opportunity.bucket(), BUCKETS)),
                keep(raw.riskMap(), (SectorOutlook.Risk risk) -> !isBlank(risk.risk())
                        && isOneOf(risk.level(), LEVELS)),
                cyclePosition,
                verdict);
        boolean isEmpty = clean.demandDrivers().isEmpty() && clean.regulation().isEmpty()
                && clean.opportunities().isEmpty() && clean.riskMap().isEmpty() && clean.verdict() == null;
        return isEmpty ? null : clean;
    }

    private static Double cleanShare(Double share) {
        return isBetween(share, 0, 100) ? share : null;
    }

    private static boolean isOneOf(String value, Set<String> allowed) {
        return value != null && allowed.contains(value);
    }

    private static String orElse(String value, Set<String> allowed, String fallback) {
        return isOneOf(value, allowed) ? value : fallback;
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
