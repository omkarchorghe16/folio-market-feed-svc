package com.stocknews.mutualfund;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * What the mutual fund read endpoints answer. Amounts are in crores of rupees; returns, ratios and weights in percent.
 * Any value may be null when the provider gave none.
 */
public final class MutualFundCatalogDtos {
    private MutualFundCatalogDtos() {
    }

    /** dataAsOf is the latest NAV date in the catalog. */
    public record GroupsResponse(List<Group> groups, int fundCount, LocalDate dataAsOf) {
    }

    /** name is Equity, Debt, Hybrid, Commodities or Other. */
    public record Group(String name, int fundCount, List<CategoryRow> categories) {
    }

    public record CategoryRow(String key, String group, String name, String helperText, int fundCount,
            BigDecimal aumCrore) {
    }

    /** One fund in a list, as its Direct Growth plan. */
    public record FundRow(String schemeCode, String name, String fundName, String amcCode, String amcName,
            String categoryKey, String categoryName, String groupName, BigDecimal aumCrore, BigDecimal expenseRatio,
            BigDecimal return1y, BigDecimal return3y, BigDecimal return5y, String risk, Integer riskRating,
            Integer rating, BigDecimal nav, LocalDate navDate, String logoUrl) {
    }

    public record FundPage(List<FundRow> funds, int page, int size, long total) {
    }

    /** aumCrore is the fund house's total; fundCount counts its funds in the catalog. */
    public record AmcRow(String code, String name, BigDecimal aumCrore, Integer rank, int fundCount) {
    }

    public record FundDetail(String schemeCode, String slug, String name, String fundName, String isin,
            String planType, String schemeType, AmcInfo amc, CategoryInfo category, BigDecimal nav, LocalDate navDate,
            BigDecimal aumCrore, BigDecimal expenseRatio, BigDecimal portfolioTurnover, String benchmark,
            String benchmarkName, String risk, Integer riskRating, Integer rating, LocalDate launchDate,
            String exitLoad, BigDecimal minLumpsum, BigDecimal minSip, String lockIn, String description,
            boolean availableForInvestment, boolean closed, Returns returns, List<Manager> managers, List<Plan> plans,
            List<Holding> holdings, List<Share> sectorAllocation, List<Share> assetAllocation,
            LocalDate portfolioDate, Instant detailSyncedAt) {
    }

    public record AmcInfo(String code, String name, BigDecimal aumCrore, Integer rank, LocalDate launchDate,
            String website, String description, int fundCount) {
    }

    public record CategoryInfo(String key, String group, String name, String helperText, String description,
            String taxImpact) {
    }

    public record Returns(BigDecimal return1d, BigDecimal return1w, BigDecimal return1m, BigDecimal return3m,
            BigDecimal return6m, BigDecimal return1y, BigDecimal return3y, BigDecimal return5y, BigDecimal return10y,
            BigDecimal sinceLaunch, BigDecimal categoryReturn1y, BigDecimal categoryReturn3y,
            BigDecimal categoryReturn5y, BigDecimal sharpeRatio, BigDecimal sortinoRatio, BigDecimal alpha,
            BigDecimal beta, BigDecimal standardDeviation, Integer rank1y, Integer rank3y, Integer rank5y,
            Integer rankCount1y, Integer rankCount3y, Integer rankCount5y) {
    }

    public record Manager(String name, String education, String experience, LocalDate since) {
    }

    /** One plan (Direct or Regular) of the fund. */
    public record Plan(String planType, String schemeType, String schemeCode, BigDecimal nav, LocalDate navDate,
            BigDecimal expenseRatio, BigDecimal return1y, BigDecimal return3y, BigDecimal return5y,
            BigDecimal sinceLaunch, boolean availableForInvestment) {
    }

    /**
     * marketValueCrore is what the fund holds of it. companyMarketCapCrore is what the whole company is worth on NSE, for its size
     * (large, mid or small cap); null for anything but shares, and for a company that is not listed or not recognised by its name.
     */
    public record Holding(String companyName, String sectorName, String instrumentName, String assetClass,
            String rating, BigDecimal weightPercent, BigDecimal marketValueCrore, BigDecimal companyMarketCapCrore) {
    }

    /** A sector or asset class and its share of the fund's assets. */
    public record Share(String name, BigDecimal percent) {
    }
}
