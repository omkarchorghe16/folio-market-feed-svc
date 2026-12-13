package com.stocknews.research;

import com.stocknews.ai.AiProvider;
import com.stocknews.common.model.SectorMarket;
import java.time.Instant;
import java.util.List;

/**
 * Everything saved about one sector, or one industry in it, and what is happening now.
 *
 * @param industryId null for a sector
 * @param pending  providers writing an analysis now; ask again until empty
 * @param failures why the latest request to a provider gave nothing; any saved analysis is unchanged
 */
public record SectorAnalysesResponse(Integer sectorId, String sectorName, Integer industryId, String industryName,
        String description, SectorMarket market, List<Analysis> analyses, List<AiProvider> pending, List<Failure> failures, List<ProviderStatus> providers) {

    public record Analysis(AiProvider provider, String model, Instant generatedAt, SectorAnalysisContent content,
            List<TickerCheck> tickerChecks) {
    }

    public record Failure(AiProvider provider, String message) {
    }

    /** configured is false without an API key. */
    public record ProviderStatus(AiProvider provider, boolean configured) {
    }
}
