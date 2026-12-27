package com.stocknews.research;

import java.util.List;

/**
 * The global landscape, competition and profitability of a sector. Levels are LOW, MEDIUM or HIGH; shares are null
 * when unknown.
 */
public record SectorCompetition(
        List<Country> countries,
        List<ResourceControl> resourceControl,
        String globalComparison,
        String concentration,
        List<Force> fiveForces,
        List<Competitor> competitors,
        List<Profitability> profitability,
        List<Cost> costStructure,
        String pricingPower) {

    public record Country(String country, Double sharePercent, String strengths, List<String> companies,
            String tradePosition) {
    }

    public record ResourceControl(String resource, String controlledBy, String note) {
    }

    /** force is ENTRY_BARRIERS, SUPPLIER_POWER, BUYER_POWER, SUBSTITUTES or RIVALRY. */
    public record Force(String force, String rating, String reason) {
    }

    /** position is LEADER, CHALLENGER, NICHE or EMERGING; peRatio is null in older analyses. */
    public record Competitor(String name, String symbol, String position, Double marketSharePercent,
            String peRatio, String businessModel, String advantage, String positive, String negative) {
    }

    public record Profitability(String metric, String typicalRange, String note) {
    }

    public record Cost(String item, Double sharePercent, String volatility) {
    }
}
