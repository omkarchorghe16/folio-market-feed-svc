package com.stocknews.research;

import java.util.List;

/**
 * A sector analysis as saved and returned: text plus the data the app draws as tiles, charts and diagrams. Lists are
 * never null; competition and outlook are null when the provider did not write them. All figures are AI estimates.
 */
public record SectorAnalysisContent(
        String summary,
        String businessModel,
        List<KeyMetric> keyMetrics,
        MarketSize marketSize,
        List<Segment> segments,
        List<Industry> industries,
        List<ValueChainStage> valueChain,
        List<Company> companies,
        List<Point> growthDrivers,
        List<Point> risks,
        Swot swot,
        List<Development> developments,
        SectorCompetition competition,
        SectorOutlook outlook) {

    /** An industry report lists no industries of its own. */
    public SectorAnalysisContent withoutIndustries() {
        return new SectorAnalysisContent(summary, businessModel, keyMetrics, marketSize, segments, List.of(),
                valueChain, companies, growthDrivers, risks, swot, developments, competition, outlook);
    }

    public SectorAnalysisContent withExtraSections(SectorCompetition newCompetition, SectorOutlook newOutlook) {
        return new SectorAnalysisContent(summary, businessModel, keyMetrics, marketSize, segments, industries,
                valueChain, companies, growthDrivers, risks, swot, developments, newCompetition, newOutlook);
    }

    public record KeyMetric(String label, String value, String note) {
    }

    public record MarketSize(String unit, List<MarketSizePoint> points) {
    }

    public record MarketSizePoint(Integer year, Double value, boolean forecast) {
    }

    public record Segment(String name, Double sharePercent) {
    }

    /** outlook is POSITIVE, NEUTRAL or NEGATIVE. */
    public record Industry(String name, String description, Double growthPercent, String outlook) {
    }

    public record ValueChainStage(String stage, String description, List<String> players) {
    }

    public record Company(String name, String symbol, String role) {
    }

    public record Point(String title, String detail) {
    }

    public record Swot(List<String> strengths, List<String> weaknesses, List<String> opportunities,
            List<String> threats) {
    }

    public record Development(String period, String title, String detail) {
    }
}
