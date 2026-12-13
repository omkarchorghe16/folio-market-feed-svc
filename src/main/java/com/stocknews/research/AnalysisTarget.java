package com.stocknews.research;

import com.stocknews.common.model.SectorMarket;

/** What an analysis is of: a sector, or with an industryId one industry inside it. */
public record AnalysisTarget(SectorMarket market, Integer sectorId, Integer industryId) {

    public static AnalysisTarget ofSector(SectorMarket market, Integer sectorId) {
        return new AnalysisTarget(market, sectorId, null);
    }

    public boolean isIndustry() {
        return industryId != null;
    }
}
