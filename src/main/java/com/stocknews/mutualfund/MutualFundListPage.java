package com.stocknews.mutualfund;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * One page of the provider's fund list.
 *
 * @param totalResults how many funds the whole list has
 */
public record MutualFundListPage(int totalResults, List<Listing> funds) {

    /**
     * What the list says about one fund plan. Amounts are in crores of rupees, returns in percent; any value may be
     * null.
     */
    public record Listing(String schemeCode, String slug, String schemeName, String fundName, String amcCode,
            String amcName, String group, String category, String planType, String schemeType, BigDecimal aumCrore,
            BigDecimal return1d, BigDecimal return1y, BigDecimal return3y, String risk, Integer riskRating,
            Integer rating, BigDecimal minLumpsum, BigDecimal minSip, String logoUrl, LocalDate launchDate,
            boolean availableForInvestment) {
    }
}
