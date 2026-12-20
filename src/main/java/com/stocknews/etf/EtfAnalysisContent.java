package com.stocknews.etf;

import com.stocknews.ai.AnalysisNewsItem;
import com.stocknews.ai.AnalysisSection;
import com.stocknews.ai.StockRow;

import java.util.List;

/**
 * An AI analysis of one ETF. Every figure is an estimate from the model's training data. Lists are never null;
 * performance, fundamentals and verdict are null when not written, and stocks is empty
 * when the provider's quota has no room for it. sections are the parts the editable prompt asks for that the fields
 * cannot hold; news is found by the server, with links from the news source.
 */
public record EtfAnalysisContent(
        String summary,
        String objective,
        List<Metric> keyFacts,
        Fundamentals fundamentals,
        List<Holding> holdings,
        List<Weight> sectors,
        Performance performance,
        List<Driver> drivers,
        List<Risk> risks,
        List<Alternative> alternatives,
        String suitability,
        String taxation,
        Verdict verdict,
        String notes,
        List<StockRow> stocks,
        List<AnalysisSection> sections,
        List<AnalysisNewsItem> news) {

    public EtfAnalysisContent withNews(List<AnalysisNewsItem> found) {
        return new EtfAnalysisContent(summary, objective, keyFacts, fundamentals, holdings, sectors, performance,
                drivers, risks, alternatives, suitability, taxation, verdict, notes, stocks, sections, found);
    }

    public record Metric(String label, String value, String note) {
    }

    /**
     * The numbers behind the analysis, in groups such as Valuation or Quality (of the holdings). asOf is the fiscal period they come from;
     * a group's rating is STRONG, AVERAGE or WEAK, or empty when the model gave none.
     */
    public record Fundamentals(String asOf, List<FundamentalGroup> groups, String assessment) {
    }

    public record FundamentalGroup(String name, String rating, List<Metric> metrics) {
    }

    /** weightPercent is null when the model cannot estimate it. */
    public record Holding(String name, String symbol, Double weightPercent) {
    }

    public record Weight(String name, Double percent) {
    }

    /** percent is null when the model cannot estimate it. */
    public record Performance(String asOf, List<Return> returns, List<Metric> risk, String notes) {
    }

    public record Return(String period, Double percent) {
    }

    /** effect is TAILWIND, HEADWIND or NEUTRAL; impact is LOW, MEDIUM or HIGH. */
    public record Driver(String title, String effect, String impact, String detail) {
    }

    /** level is LOW, MEDIUM or HIGH. */
    public record Risk(String title, String level, String detail) {
    }

    /** scale is LARGE, MID or SMALL by assets under management among ETFs of the same kind, or empty; aum is a rough size. */
    public record Alternative(String name, String symbol, String scale, String aum, String comparison) {
    }

    /**
     * attractiveness and opportunity are HIGH, MEDIUM or LOW; riskLevel LOW, MEDIUM, HIGH or VERY_HIGH; cost LOW, MEDIUM
     * or HIGH. An assessment, not advice.
     */
    public record Verdict(String attractiveness, String riskLevel, String cost, String opportunity,
            List<String> researchFurther, List<String> avoid, String reasoning) {
    }
}
