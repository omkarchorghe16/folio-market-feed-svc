package com.stocknews.latest;

import com.stocknews.ai.AiProvider;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "A saved AI analysis in short, with what is needed to open it")
public record LatestAnalysis(
        Kind kind,
        @Schema(description = "ETF and COIN: the ticker. ETF_TYPE and GROUP: the name. IPO: the id in the IPO list. SECTOR and "
                + "INDUSTRY: the id") String key,
        @Schema(description = "Missing for an IPO, and for an ETF saved without one") String name,
        @Schema(description = "INDUSTRY only: the sector it is in") Integer sectorId,
        @Schema(description = "INDUSTRY only") String sectorName,
        AiProvider provider,
        Instant generatedAt,
        @Schema(description = "HIGH, MEDIUM or LOW; missing for an IPO and when the AI did not give it") String attractiveness,
        @Schema(description = "LOW, MEDIUM, HIGH or VERY_HIGH; missing for a sector and when the AI did not give it") String riskLevel,
        String summary) {

    public enum Kind {
        ETF_TYPE, ETF, COIN, GROUP, IPO, SECTOR, INDUSTRY
    }
}
