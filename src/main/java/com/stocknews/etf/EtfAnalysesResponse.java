package com.stocknews.etf;

import com.stocknews.ai.AiProvider;
import com.stocknews.research.SectorAnalysesResponse.Failure;
import com.stocknews.research.SectorAnalysesResponse.ProviderStatus;

import java.time.Instant;
import java.util.List;

/**
 * Everything saved about one ETF, and what is happening now.
 *
 * @param pending  providers writing an analysis now; ask again until empty
 * @param failures why the latest request to a provider gave nothing; any saved analysis is unchanged
 */
public record EtfAnalysesResponse(String market, String symbol, List<Analysis> analyses, List<AiProvider> pending,
        List<Failure> failures, List<ProviderStatus> providers) {

    public record Analysis(AiProvider provider, String model, Instant generatedAt, EtfAnalysisContent content) {
    }
}
