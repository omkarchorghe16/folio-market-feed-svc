package com.stocknews.etf;

import com.stocknews.ai.StockRow;

import java.util.List;

/**
 * An AI analysis of one ETF. Every figure is an estimate from the model's training data. Lists are never null;
 * performance and verdict are null when not written, and stocks is empty
 * when the provider's quota has no room for it.
 */
public record EtfAnalysisContent(
        String summary,
        String objective,
        List<Metric> keyFacts,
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
        List<StockRow> stocks) {

    public record Metric(String label, String value, String note) {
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

    public record Alternative(String name, String symbol, String comparison) {
    }

    /**
     * attractiveness and opportunity are HIGH, MEDIUM or LOW; riskLevel LOW, MEDIUM, HIGH or VERY_HIGH; cost LOW, MEDIUM
     * or HIGH. An assessment, not advice.
     */
    public record Verdict(String attractiveness, String riskLevel, String cost, String opportunity,
            List<String> researchFurther, List<String> avoid, String reasoning) {
    }
}
