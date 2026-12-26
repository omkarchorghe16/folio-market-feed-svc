package com.stocknews.ipo;

import com.stocknews.ai.AnalysisSection;
import java.util.List;

/**
 * An AI analysis of one IPO. Every figure is an estimate from the model's training data. Levels are LOW, MEDIUM or
 * HIGH (risk) and ATTRACTIVE, FAIR, EXPENSIVE or UNCLEAR (valuation).
 */
public record IpoAnalysisContent(
        String summary,
        String businessModel,
        List<Highlight> highlights,
        List<Proceeds> useOfProceeds,
        List<Point> strengths,
        List<Risk> risks,
        List<Peer> peers,
        Valuation valuation,
        List<String> redFlags,
        List<String> checklist,
        Verdict verdict,
        String notes,
        List<AnalysisSection> sections) {

    public record Highlight(String label, String value, String note) {
    }

    /** sharePercent is null when the model cannot estimate it. */
    public record Proceeds(String purpose, Double sharePercent, String detail) {
    }

    public record Point(String title, String detail) {
    }

    public record Risk(String title, String level, String detail) {
    }

    public record Peer(String name, String symbol, String comparison) {
    }

    public record Valuation(String assessment, String reasoning) {
    }

    /** riskLevel is LOW, MEDIUM, HIGH or VERY_HIGH. An assessment of the IPO's risk, not advice. */
    public record Verdict(String riskLevel, String suitedFor, String reasoning) {
    }
}
