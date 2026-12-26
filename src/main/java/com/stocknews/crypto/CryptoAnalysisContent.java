package com.stocknews.crypto;

import com.stocknews.ai.AnalysisSection;
import java.util.List;

/**
 * An AI analysis of one coin or one group of coins. Every figure is an estimate from the model's training data. Lists
 * are never null; tokenomics, performance and verdict are null when not written. For a group, coins lists the coins
 * worth knowing in it.
 */
public record CryptoAnalysisContent(
        String summary,
        String whatItIs,
        List<String> useCases,
        List<Metric> stats,
        List<Point> technology,
        Tokenomics tokenomics,
        List<CoinRow> coins,
        Performance performance,
        List<Driver> drivers,
        List<Risk> risks,
        List<Competitor> competitors,
        List<Development> developments,
        String regulation,
        String security,
        Verdict verdict,
        String notes,
        List<AnalysisSection> sections) {

    public record Metric(String label, String value, String note) {
    }

    public record Point(String title, String detail) {
    }

    public record Tokenomics(String summary, List<Metric> metrics) {
    }

    public record CoinRow(String name, String symbol, String note) {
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

    public record Competitor(String name, String symbol, String comparison) {
    }

    public record Development(String period, String title, String detail) {
    }

    /**
     * attractiveness is HIGH, MEDIUM or LOW; riskLevel LOW, MEDIUM, HIGH or VERY_HIGH; maturity ESTABLISHED, GROWING or
     * SPECULATIVE; opportunity LOW, MEDIUM or HIGH. An assessment, not advice.
     */
    public record Verdict(String attractiveness, String riskLevel, String maturity, String opportunity,
            List<String> researchFurther, List<String> avoid, String reasoning) {
    }
}
