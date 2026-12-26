package com.stocknews.stock;

import com.stocknews.ai.AnalysisEntries;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.AnalysisSections;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.stocknews.stock.StockAnalysisContent.OrderBook;
import com.stocknews.stock.StockAnalysisContent.OrderBookPoint;
import com.stocknews.stock.StockAnalysisContent.Driver;
import com.stocknews.stock.StockAnalysisContent.FundamentalGroup;
import com.stocknews.stock.StockAnalysisContent.Fundamentals;
import com.stocknews.stock.StockAnalysisContent.Metric;
import com.stocknews.stock.StockAnalysisContent.Peer;
import com.stocknews.stock.StockAnalysisContent.Performance;
import com.stocknews.stock.StockAnalysisContent.Return;
import com.stocknews.stock.StockAnalysisContent.Risk;
import com.stocknews.stock.StockAnalysisContent.Verdict;
import com.stocknews.stock.StockAnalysisContent.Weight;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** Checks an AI answer about a stock before it is saved: entries without their essential values are left out. */
@Component
public class StockAnalysisParser {
    private static final Set<String> EFFECTS = Set.of("TAILWIND", "HEADWIND", "NEUTRAL");
    private static final Set<String> RATINGS = Set.of("STRONG", "AVERAGE", "WEAK");
    private static final Set<String> SCALES = Set.of("LARGE", "MID", "SMALL");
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
                cleanFundamentals(raw.fundamentals()),
                cleanOrderBook(raw.orderBook()),
                AnalysisEntries.keep(raw.segments()),
                cleanPerformance(raw.performance()),
                texts(raw.strengths()),
                texts(raw.weaknesses()),
                AnalysisEntries.keep(raw.drivers()).stream()
                        .map(driver -> new Driver(driver.title(), orElse(driver.effect(), EFFECTS, "NEUTRAL"),
                                orElse(driver.impact(), LEVELS, "MEDIUM"), driver.detail()))
                        .toList(),
                AnalysisEntries.keep(raw.risks()).stream()
                        .map(risk -> new Risk(risk.title(), orElse(risk.level(), LEVELS, "MEDIUM"), risk.detail()))
                        .toList(),
                AnalysisEntries.keep(raw.peers()).stream()
                        .map(peer -> new Peer(peer.name(), peer.symbol(), orElse(peer.scale(), SCALES, ""), peer.marketCap(),
                                peer.comparison()))
                        .toList(),
                raw.valuation(),
                raw.outlook(),
                cleanVerdict(raw.verdict()),
                raw.notes(),
                AnalysisSections.clean(raw.sections()),
                AnalysisSections.cleanNews(raw.news()));
    }

    private static Fundamentals cleanFundamentals(Fundamentals raw) {
        if (raw == null) {
            return null;
        }
        List<FundamentalGroup> groups = AnalysisEntries.keep(raw.groups()).stream()
                .map(group -> new FundamentalGroup(group.name(), orElse(group.rating(), RATINGS, ""),
                        metrics(group.metrics())))
                .filter(group -> !group.metrics().isEmpty() || !group.rating().isEmpty())
                .toList();
        return groups.isEmpty() && isBlank(raw.assessment()) ? null : new Fundamentals(raw.asOf(), groups, raw.assessment());
    }

    private static OrderBook cleanOrderBook(OrderBook raw) {
        if (raw == null) {
            return null;
        }
        List<OrderBookPoint> history = AnalysisEntries.keep(raw.history());
        boolean isEmpty = raw.amount() == null && history.isEmpty() && raw.yearsOfRevenue() == null
                && raw.percentOfMarketValue() == null && isBlank(raw.note());
        return isEmpty ? null : new OrderBook(raw.amount(), raw.asOf(), history, raw.yearsOfRevenue(),
                raw.percentOfMarketValue(), raw.note());
    }

    private static Performance cleanPerformance(Performance raw) {
        return raw == null ? null : new Performance(raw.asOf(),
                AnalysisEntries.keep(raw.returns()),
                metrics(raw.risk()), raw.notes());
    }

    private static Verdict cleanVerdict(Verdict raw) {
        return raw == null ? null : new Verdict(
                orElse(raw.attractiveness(), LEVELS, "MEDIUM"), orElse(raw.riskLevel(), RISK_LEVELS, "MEDIUM"),
                orElse(raw.valuation(), VALUATIONS, "FAIR"), orElse(raw.opportunity(), LEVELS, "MEDIUM"),
                texts(raw.researchFurther()), texts(raw.watch()), raw.reasoning());
    }

    private static List<Metric> metrics(List<Metric> raw) {
        return AnalysisEntries.keep(raw).stream()
                .map(metric -> isBlank(metric.value()) ? new Metric(metric.label(), "—", metric.note()) : metric)
                .toList();
    }

    private static String orElse(String value, Set<String> allowed, String fallback) {
        String normalized = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        return allowed.contains(normalized) ? normalized : fallback;
    }

    private static List<String> texts(List<String> texts) {
        return texts == null ? List.of() : texts.stream().filter(text -> !isBlank(text)).toList();
    }


    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
