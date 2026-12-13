package com.stocknews.stock;

import java.util.List;

/**
 * An AI analysis of one company's stock. Every figure is an estimate from the model's training data. Lists are never
 * null; performance and verdict are null when not written.
 */
public record StockAnalysisContent(
        String summary,
        String business,
        List<Metric> keyFacts,
        List<Weight> segments,
        Performance performance,
        List<String> strengths,
        List<String> weaknesses,
        List<Driver> drivers,
        List<Risk> risks,
        List<Peer> peers,
        String valuation,
        String outlook,
        Verdict verdict,
        String notes) {

    public record Metric(String label, String value, String note) {
    }

    /** A share of revenue, such as a business segment or a region; percent is null when unknown. */
    public record Weight(String name, Double percent) {
    }

    public record Performance(String asOf, List<Return> returns, List<Metric> risk, String notes) {
    }

    /** percent is null when the model cannot estimate it. */
    public record Return(String period, Double percent) {
    }

    /** effect is TAILWIND, HEADWIND or NEUTRAL; impact is LOW, MEDIUM or HIGH. */
    public record Driver(String title, String effect, String impact, String detail) {
    }

    /** level is LOW, MEDIUM or HIGH. */
    public record Risk(String title, String level, String detail) {
    }

    public record Peer(String name, String symbol, String comparison) {
    }

    /**
     * attractiveness and opportunity are HIGH, MEDIUM or LOW; riskLevel LOW, MEDIUM, HIGH or VERY_HIGH; valuation CHEAP,
     * FAIR or EXPENSIVE. An assessment, not advice.
     */
    public record Verdict(String attractiveness, String riskLevel, String valuation, String opportunity,
            List<String> researchFurther, List<String> watch, String reasoning) {
    }
}
