package com.stocknews.dto;

import com.stocknews.dto.SectorAnalysesResponse.Failure;
import com.stocknews.dto.SectorAnalysesResponse.ProviderStatus;
import com.stocknews.model.AiProvider;

import java.time.Instant;
import java.util.List;

/**
 * Everything saved about one stock, and what is happening now.
 *
 * @param pending  providers writing an analysis now; ask again until empty
 * @param failures why the latest request to a provider gave nothing; any saved analysis is unchanged
 */
public record StockAnalysesResponse(String market, String symbol, List<Analysis> analyses, List<AiProvider> pending,
        List<Failure> failures, List<ProviderStatus> providers) {

    /** generatedAt is when the prompt last ran for this stock and provider. */
    public record Analysis(AiProvider provider, String model, Instant generatedAt, StockAnalysisContent content) {
    }
}
