package com.stocknews.etf;

import com.stocknews.ai.AnalysisSection;
import com.stocknews.ai.StockRow;

import java.util.List;

/**
 * An AI analysis of one ETF type (such as Nifty 50 or Gold). Every figure is an estimate from the model's training
 * data. Lists are never null; lifeCycle, performance, costs, tax, valuation and verdict are null when not written.
 * The first part (summary to verdict, notes) is written by every provider; the rest, including the stocks, only by a
 * provider with enough free quota, so it is empty or null in an analysis written without it. A type that holds no
 * companies has no stocks either.
 */
public record EtfTypeAnalysisContent(
        String summary,
        List<String> usedFor,
        String boundaries,
        List<Metric> categoryStats,
        List<Share> composition,
        List<Holding> topHoldings,
        List<Point> howItWorks,
        String structure,
        List<IndexInfo> indices,
        List<Share> countries,
        List<Development> developments,
        List<CalendarYear> calendarYears,
        LifeCycle lifeCycle,
        List<Driver> drivers,
        List<Share> issuers,
        Performance performance,
        Costs costs,
        Tax tax,
        Valuation valuation,
        List<Comparison> comparisons,
        String portfolioRole,
        List<Risk> risks,
        List<EtfRow> etfs,
        List<Pick> bestEtfs,
        List<Pick> worstEtfs,
        List<FundAlternative> fundAlternatives,
        Verdict verdict,
        List<String> sources,
        String notes,
        List<StockRow> stocks,
        List<AnalysisSection> sections) {

    /** This analysis with the sections of the second part taken from another answer. */
    public EtfTypeAnalysisContent withExtraSections(EtfTypeAnalysisContent extra) {
        return new EtfTypeAnalysisContent(summary, usedFor, boundaries, categoryStats, composition, topHoldings,
                extra.howItWorks, extra.structure, extra.indices, extra.countries, extra.developments,
                extra.calendarYears, extra.lifeCycle, drivers, extra.issuers, extra.performance, extra.costs,
                extra.tax, extra.valuation, extra.comparisons, extra.portfolioRole, risks, etfs, bestEtfs,
                extra.worstEtfs, extra.fundAlternatives, verdict, extra.sources, notes, stocks, extra.sections);
    }

    /** This analysis with the stock table of the third part. */
    public EtfTypeAnalysisContent withStocks(List<StockRow> newStocks) {
        return new EtfTypeAnalysisContent(summary, usedFor, boundaries, categoryStats, composition, topHoldings,
                howItWorks, structure, indices, countries, developments, calendarYears, lifeCycle, drivers, issuers,
                performance, costs, tax, valuation, comparisons, portfolioRole, risks, etfs, bestEtfs, worstEtfs,
                fundAlternatives, verdict, sources, notes, newStocks, sections);
    }

    public record Metric(String label, String value, String note) {
    }

    /** sharePercent is null when the model cannot estimate it. */
    public record Share(String name, Double sharePercent, String note) {
    }

    public record Holding(String name, String symbol, Double weightPercent, String note) {
    }

    public record Point(String title, String detail) {
    }

    public record IndexInfo(String name, String provider, String constituents, String weighting, String note) {
    }

    public record Development(String period, String title, String detail) {
    }

    /** stage is EMERGING, GROWING, MATURE, DECLINING or NOT_APPLICABLE; nature is CYCLICAL, SECULAR, DEFENSIVE, HEDGE or MIXED. */
    public record LifeCycle(String stage, String nature, String reasoning) {
    }

    /** effect is TAILWIND, HEADWIND or NEUTRAL; impact is LOW, MEDIUM or HIGH. */
    public record Driver(String title, String effect, String impact, String detail) {
    }

    public record Performance(String asOf, List<Return> returns, List<Metric> risk, String notes) {
    }

    public record Return(String period, Double categoryPercent, Double benchmarkPercent) {
    }

    public record CalendarYear(Integer year, Double percent) {
    }

    public record Costs(String expenseRatio, String tracking, String liquidity, List<String> hiddenCosts) {
    }

    public record Tax(String summary, String crossBorder) {
    }

    /** assessment is CHEAP, FAIR, EXPENSIVE or UNCLEAR. */
    public record Valuation(String assessment, List<Metric> metrics, String reasoning) {
    }

    public record Comparison(String name, String comparison) {
    }

    /** level is LOW, MEDIUM or HIGH. */
    public record Risk(String title, String level, String detail) {
    }

    public record EtfRow(String name, String symbol, String issuer, String expenseRatio, String aum, String note) {
    }

    public record Pick(String name, String symbol, String reason) {
    }

    public record FundAlternative(String name, String provider, String note) {
    }

    /**
     * attractiveness is HIGH, MEDIUM or LOW; riskLevel LOW, MEDIUM, HIGH or VERY_HIGH; diversification
     * WELL_DIVERSIFIED, CONCENTRATED or NOT_APPLICABLE; productQuality STRONG, AVERAGE or WEAK; opportunity LOW, MEDIUM
     * or HIGH. An assessment of the type, not advice.
     */
    public record Verdict(String attractiveness, String riskLevel, String diversification, String productQuality,
            String opportunity, List<String> researchFurther, List<String> avoid, String reasoning) {
    }
}
