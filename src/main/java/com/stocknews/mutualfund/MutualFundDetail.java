package com.stocknews.mutualfund;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Everything the provider gives about one fund plan. Amounts are in crores of rupees and returns in percent; any value
 * may be null. directSchemeCode names the Direct plan of the same fund (equal to schemeCode for a Direct plan).
 *
 * @param rawJson the provider's answer, kept so fields can be mapped again later without fetching
 */
public record MutualFundDetail(String schemeCode, String directSchemeCode, String slug, String regularSlug,
        String schemeName, String fundName, String planType, String schemeType, String isin, Amc amc,
        Category category, BigDecimal nav, LocalDate navDate, BigDecimal aumCrore, BigDecimal expenseRatio,
        BigDecimal baseExpenseRatio, BigDecimal portfolioTurnover, String benchmark, String benchmarkName, String risk,
        Integer rating, LocalDate launchDate, String exitLoad, BigDecimal minLumpsum, BigDecimal minSip,
        String lockIn, String description, String fundManagerNames, String logoUrl, boolean availableForInvestment,
        boolean closed, Returns returns, List<Manager> managers, List<Holding> holdings, String rawJson) {

    public record Amc(String code, String name, BigDecimal aumCrore, Integer rank, LocalDate launchDate,
            String website, String description) {
    }

    /** group is Equity, Debt, Hybrid, Commodities or Other; name is the category within it, such as Flexi Cap. */
    public record Category(String group, String name, String helperText, String description, String taxImpact) {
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

    /** weightPercent is the share of the fund's assets. */
    public record Holding(String companyName, String sectorName, String instrumentName, String natureName,
            String rating, BigDecimal marketValueCrore, BigDecimal weightPercent, LocalDate portfolioDate) {
    }
}
