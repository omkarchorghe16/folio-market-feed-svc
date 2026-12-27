package com.stocknews.stock;

import com.stocknews.ai.AnalysisNewsItem;
import com.stocknews.ai.AnalysisSection;

import java.util.List;

/**
 * An AI analysis of one company's stock. Every figure is an estimate from the model's training data. Lists are never
 * null; performance, fundamentals and verdict are null when not written (an analysis saved before fundamentals existed
 * has none). sections are the parts of the answer that the editable prompt asks for and the fields cannot hold; news
 * is found by the server, with links from the news source.
 */
public record StockAnalysisContent(
        String summary,
        String business,
        List<Metric> keyFacts,
        Fundamentals fundamentals,
        OrderBook orderBook,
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
        String notes,
        List<AnalysisSection> sections,
        List<AnalysisNewsItem> news) {

    public StockAnalysisContent withNews(List<AnalysisNewsItem> found) {
        return new StockAnalysisContent(summary, business, keyFacts, fundamentals, orderBook, segments, performance,
                strengths,
                weaknesses, drivers, risks, peers, valuation, outlook, verdict, notes, sections, found);
    }

    public record Metric(String label, String value, String note) {
    }

    /**
     * The numbers behind the analysis, in groups such as Growth or Valuation. asOf is the fiscal period they come from;
     * a group's rating is STRONG, AVERAGE or WEAK, or empty when the model gave none.
     */
    public record Fundamentals(String asOf, List<FundamentalGroup> groups, String assessment) {
    }

    public record FundamentalGroup(String name, String rating, List<Metric> metrics) {
    }

    /**
     * Work ordered and not yet delivered, in US$ billion for a US stock and ₹ crore for an Indian one. history is the
     * same figure at earlier dates; yearsOfRevenue is the order book over a year's revenue and percentOfMarketValue
     * the order book over the market value, in percent. Numbers are null when unknown; note says when a company's
     * business has no order book.
     */
    public record OrderBook(Double amount, String asOf, List<OrderBookPoint> history, Double yearsOfRevenue,
            Double percentOfMarketValue, String note) {
    }

    public record OrderBookPoint(String period, Double amount) {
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

    /**
     * scale is LARGE, MID or SMALL by market value as the market draws those lines, or empty; marketCap is a rough size.
     * niche is the narrow business it shares with the company; niche and peRatio are null in older analyses.
     */
    public record Peer(String name, String symbol, String scale, String marketCap, String niche, String peRatio,
            String comparison) {
    }

    /**
     * attractiveness and opportunity are HIGH, MEDIUM or LOW; riskLevel LOW, MEDIUM, HIGH or VERY_HIGH; valuation CHEAP,
     * FAIR or EXPENSIVE. An assessment, not advice.
     */
    public record Verdict(String attractiveness, String riskLevel, String valuation, String opportunity,
            List<String> researchFurther, List<String> watch, String reasoning) {
    }
}
