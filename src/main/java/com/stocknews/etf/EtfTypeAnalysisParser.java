package com.stocknews.etf;

import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.StockRow;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.stocknews.etf.EtfTypeAnalysisContent.CalendarYear;
import com.stocknews.etf.EtfTypeAnalysisContent.Comparison;
import com.stocknews.etf.EtfTypeAnalysisContent.Costs;
import com.stocknews.etf.EtfTypeAnalysisContent.Development;
import com.stocknews.etf.EtfTypeAnalysisContent.Driver;
import com.stocknews.etf.EtfTypeAnalysisContent.EtfRow;
import com.stocknews.etf.EtfTypeAnalysisContent.FundAlternative;
import com.stocknews.etf.EtfTypeAnalysisContent.Holding;
import com.stocknews.etf.EtfTypeAnalysisContent.IndexInfo;
import com.stocknews.etf.EtfTypeAnalysisContent.LifeCycle;
import com.stocknews.etf.EtfTypeAnalysisContent.Metric;
import com.stocknews.etf.EtfTypeAnalysisContent.Performance;
import com.stocknews.etf.EtfTypeAnalysisContent.Pick;
import com.stocknews.etf.EtfTypeAnalysisContent.Point;
import com.stocknews.etf.EtfTypeAnalysisContent.Return;
import com.stocknews.etf.EtfTypeAnalysisContent.Risk;
import com.stocknews.etf.EtfTypeAnalysisContent.Share;
import com.stocknews.etf.EtfTypeAnalysisContent.Tax;
import com.stocknews.etf.EtfTypeAnalysisContent.Valuation;
import com.stocknews.etf.EtfTypeAnalysisContent.Verdict;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** Checks an AI answer about an ETF type before it is saved: entries without their essential values are left out. */
@Component
public class EtfTypeAnalysisParser {
    private static final Set<String> STAGES = Set.of("EMERGING", "GROWING", "MATURE", "DECLINING", "NOT_APPLICABLE");
    private static final Set<String> NATURES = Set.of("CYCLICAL", "SECULAR", "DEFENSIVE", "HEDGE", "MIXED");
    private static final Set<String> EFFECTS = Set.of("TAILWIND", "HEADWIND", "NEUTRAL");
    private static final Set<String> LEVELS = Set.of("LOW", "MEDIUM", "HIGH");
    private static final Set<String> ASSESSMENTS = Set.of("CHEAP", "FAIR", "EXPENSIVE", "UNCLEAR");
    private static final Set<String> ATTRACTIVENESS = Set.of("HIGH", "MEDIUM", "LOW");
    private static final Set<String> RISK_LEVELS = Set.of("LOW", "MEDIUM", "HIGH", "VERY_HIGH");
    private static final Set<String> DIVERSIFICATION = Set.of("WELL_DIVERSIFIED", "CONCENTRATED", "NOT_APPLICABLE");
    private static final Set<String> QUALITY = Set.of("STRONG", "AVERAGE", "WEAK");

    private final ObjectReader reader;

    public EtfTypeAnalysisParser(ObjectMapper objectMapper) {
        this.reader = objectMapper.reader().without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /**
     * A whole analysis: the first part's answer, a saved analysis, or the first part joined to the second.
     *
     * @throws AiProviderException when the text is not a usable analysis
     */
    public EtfTypeAnalysisContent parse(String json) {
        EtfTypeAnalysisContent content = clean(read(json));
        if (isBlank(content.summary())) {
            throw new AiProviderException("The AI answer had no summary");
        }
        return content;
    }

    /**
     * The second part's answer, which has no summary.
     *
     * @throws AiProviderException when the text is not valid analysis data
     */
    public EtfTypeAnalysisContent parseExtra(String json) {
        return clean(read(json));
    }

    /**
     * The third part's answer. It may name no stock: a gold or bond type holds no companies.
     *
     * @throws AiProviderException when the text is not valid analysis data
     */
    public List<StockRow> parseStocks(String json) {
        return clean(read(json)).stocks();
    }

    private EtfTypeAnalysisContent read(String json) {
        try {
            EtfTypeAnalysisContent raw = reader.forType(EtfTypeAnalysisContent.class).readValue(json);
            if (raw == null) {
                throw new AiProviderException("The AI answer was not valid analysis data");
            }
            return raw;
        } catch (JsonProcessingException exception) {
            // The cause is dropped: Jackson messages quote the answer.
            throw new AiProviderException("The AI answer was not valid analysis data");
        }
    }

    private static EtfTypeAnalysisContent clean(EtfTypeAnalysisContent raw) {
        return new EtfTypeAnalysisContent(
                raw.summary(),
                texts(raw.usedFor()),
                raw.boundaries(),
                keep(raw.categoryStats(), (Metric metric) -> !isBlank(metric.label()) && !isBlank(metric.value())),
                shares(raw.composition()),
                keep(raw.topHoldings(), (Holding holding) -> !isBlank(holding.name())).stream()
                        .map(holding -> new Holding(holding.name(), holding.symbol(), share(holding.weightPercent()),
                                holding.note()))
                        .toList(),
                keep(raw.howItWorks(), (Point step) -> !isBlank(step.title())),
                raw.structure(),
                keep(raw.indices(), (IndexInfo index) -> !isBlank(index.name())),
                shares(raw.countries()),
                keep(raw.developments(), (Development item) -> !isBlank(item.title())),
                keep(raw.calendarYears(), (CalendarYear year) -> year.year() != null),
                cleanLifeCycle(raw.lifeCycle()),
                keep(raw.drivers(), (Driver driver) -> !isBlank(driver.title())).stream()
                        .map(driver -> new Driver(driver.title(), orElse(driver.effect(), EFFECTS, "NEUTRAL"),
                                orElse(driver.impact(), LEVELS, "MEDIUM"), driver.detail()))
                        .toList(),
                shares(raw.issuers()),
                cleanPerformance(raw.performance()),
                cleanCosts(raw.costs()),
                raw.tax() == null ? null : new Tax(raw.tax().summary(), raw.tax().crossBorder()),
                cleanValuation(raw.valuation()),
                keep(raw.comparisons(), (Comparison comparison) -> !isBlank(comparison.name())),
                raw.portfolioRole(),
                keep(raw.risks(), (Risk risk) -> !isBlank(risk.title())).stream()
                        .map(risk -> new Risk(risk.title(), orElse(risk.level(), LEVELS, "MEDIUM"), risk.detail()))
                        .toList(),
                keep(raw.etfs(), (EtfRow etf) -> !isBlank(etf.name()) || !isBlank(etf.symbol())),
                keep(raw.bestEtfs(), (Pick pick) -> !isBlank(pick.name()) || !isBlank(pick.symbol())),
                keep(raw.worstEtfs(), (Pick pick) -> !isBlank(pick.name()) || !isBlank(pick.symbol())),
                keep(raw.fundAlternatives(), (FundAlternative fund) -> !isBlank(fund.name())),
                cleanVerdict(raw.verdict()),
                texts(raw.sources()),
                raw.notes(),
                StockRow.clean(raw.stocks()));
    }

    private static LifeCycle cleanLifeCycle(LifeCycle raw) {
        return raw == null ? null : new LifeCycle(orElse(raw.stage(), STAGES, "NOT_APPLICABLE"),
                orElse(raw.nature(), NATURES, "MIXED"), raw.reasoning());
    }

    private static Performance cleanPerformance(Performance raw) {
        return raw == null ? null : new Performance(raw.asOf(),
                keep(raw.returns(), (Return item) -> !isBlank(item.period())),
                keep(raw.risk(), (Metric metric) -> !isBlank(metric.label()) && !isBlank(metric.value())),
                raw.notes());
    }

    private static Costs cleanCosts(Costs raw) {
        return raw == null ? null : new Costs(raw.expenseRatio(), raw.tracking(), raw.liquidity(), texts(raw.hiddenCosts()));
    }

    private static Valuation cleanValuation(Valuation raw) {
        return raw == null ? null : new Valuation(orElse(raw.assessment(), ASSESSMENTS, "UNCLEAR"),
                keep(raw.metrics(), (Metric metric) -> !isBlank(metric.label()) && !isBlank(metric.value())),
                raw.reasoning());
    }

    private static Verdict cleanVerdict(Verdict raw) {
        return raw == null ? null : new Verdict(
                orElse(raw.attractiveness(), ATTRACTIVENESS, "MEDIUM"), orElse(raw.riskLevel(), RISK_LEVELS, "HIGH"),
                orElse(raw.diversification(), DIVERSIFICATION, "NOT_APPLICABLE"),
                orElse(raw.productQuality(), QUALITY, "AVERAGE"), orElse(raw.opportunity(), LEVELS, "MEDIUM"),
                texts(raw.researchFurther()), texts(raw.avoid()), raw.reasoning());
    }

    private static List<Share> shares(List<Share> raw) {
        return keep(raw, (Share item) -> !isBlank(item.name())).stream()
                .map(item -> new Share(item.name(), share(item.sharePercent()), item.note()))
                .toList();
    }

    /** A share outside 0 to 100 is not a share. */
    private static Double share(Double share) {
        return share != null && share >= 0 && share <= 100 ? share : null;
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
