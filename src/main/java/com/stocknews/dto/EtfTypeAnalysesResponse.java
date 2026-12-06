package com.stocknews.dto;

import com.stocknews.dto.SectorAnalysesResponse.Failure;
import com.stocknews.dto.SectorAnalysesResponse.ProviderStatus;
import com.stocknews.model.AiProvider;
import com.stocknews.model.SectorMarket;

import java.time.Instant;
import java.util.List;

/**
 * Everything saved about one ETF type, and what is happening now.
 *
 * @param pending  providers writing an analysis now; ask again until empty
 * @param failures why the latest request to a provider gave nothing; any saved analysis is unchanged
 */
public record EtfTypeAnalysesResponse(SectorMarket market, String name, List<Analysis> analyses,
        List<AiProvider> pending, List<Failure> failures, List<ProviderStatus> providers) {

    public record Analysis(AiProvider provider, String model, Instant generatedAt, EtfTypeAnalysisContent content) {
    }
}
