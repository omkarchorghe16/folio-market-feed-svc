package com.stocknews.ai;

import java.util.List;

/**
 * What a prompt asks about.
 *
 * @param industryName  the industry to analyse, or null for the whole sector
 * @param description   of the industry or sector; may be null
 * @param industryNames the sector's saved industries, which a sector analysis names the same way
 */
public record AnalysisSubject(String sectorName, String industryName, String description, List<String> industryNames) {

    public boolean isIndustry() {
        return industryName != null;
    }
}
