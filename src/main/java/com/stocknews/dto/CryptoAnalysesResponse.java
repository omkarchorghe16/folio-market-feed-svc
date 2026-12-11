package com.stocknews.dto;

import com.stocknews.dto.SectorAnalysesResponse.Failure;
import com.stocknews.dto.SectorAnalysesResponse.ProviderStatus;
import com.stocknews.model.AiProvider;

import java.time.Instant;
import java.util.List;

/**
 * Everything saved about one coin or group, and what is happening now.
 *
 * @param pending  providers writing an analysis now; ask again until empty
 * @param failures why the latest request to a provider gave nothing; any saved analysis is unchanged
 */
public record CryptoAnalysesResponse(CryptoSubjectKind kind, String name, String symbol, List<Analysis> analyses,
        List<AiProvider> pending, List<Failure> failures, List<ProviderStatus> providers) {

    public record Analysis(AiProvider provider, String model, Instant generatedAt, CryptoAnalysisContent content) {
    }
}
