package com.stocknews.mutualfund;

import com.stocknews.ai.AnalysisSection;
import com.stocknews.ai.AiProvider;
import com.stocknews.research.SectorAnalysesResponse.Failure;
import com.stocknews.research.SectorAnalysesResponse.ProviderStatus;

import java.time.Instant;
import java.util.List;

/** The AI analyses of a mutual fund category or a fund. */
public final class MutualFundAnalysisDtos {
    private MutualFundAnalysisDtos() {
    }

    /** What an analysis is about. */
    public enum SubjectKind { CATEGORY, FUND }

    /**
     * Everything saved about one subject, and what is happening now.
     *
     * @param key      the category key or the fund's scheme code
     * @param pending  providers writing an analysis now; ask again until empty
     * @param failures why the latest request to a provider gave nothing; any saved analysis is unchanged
     */
    public record AnalysesResponse(SubjectKind kind, String key, String name, List<Analysis> analyses,
            List<AiProvider> pending, List<Failure> failures, List<ProviderStatus> providers) {
    }

    public record Analysis(AiProvider provider, String model, Instant generatedAt, Content content) {
    }

    /**
     * An AI analysis. Figures it gives itself are estimates from the model's training data; the facts the prompt gave
     * come from the catalog. Lists are never null; performance and verdict are null when not written. For a category,
     * funds lists the funds worth knowing in it.
     */
    public record Content(String summary, String whatItIs, List<Metric> keyFacts, List<FundNote> funds,
            String portfolio, Performance performance, List<Driver> drivers, List<Risk> risks,
            List<FundNote> alternatives, String suitability, String taxation, Verdict verdict, String notes,
            List<AnalysisSection> sections) {
    }

    public record Metric(String label, String value, String note) {
    }

    /** A fund named in the analysis, with a short note. */
    public record FundNote(String name, String amc, String note) {
    }

    public record Performance(String asOf, String summary, List<Metric> risk) {
    }

    /** effect is TAILWIND, HEADWIND or NEUTRAL; impact is LOW, MEDIUM or HIGH. */
    public record Driver(String title, String effect, String impact, String detail) {
    }

    /** level is LOW, MEDIUM or HIGH. */
    public record Risk(String title, String level, String detail) {
    }

    /**
     * attractiveness, cost and opportunity are HIGH, MEDIUM or LOW; riskLevel LOW, MEDIUM, HIGH or VERY_HIGH. An
     * assessment, not advice.
     */
    public record Verdict(String attractiveness, String riskLevel, String cost, String opportunity,
            List<String> researchFurther, List<String> avoid, String reasoning) {
    }
}
