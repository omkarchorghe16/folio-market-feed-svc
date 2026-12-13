package com.stocknews.mutualfund;

import com.stocknews.mutualfund.MutualFundAnalysisDtos.SubjectKind;
import com.stocknews.mutualfund.MutualFundCatalogDtos.CategoryRow;
import com.stocknews.mutualfund.MutualFundCatalogDtos.FundDetail;
import com.stocknews.mutualfund.MutualFundCatalogDtos.FundRow;
import com.stocknews.mutualfund.MutualFundCatalogDtos.Holding;
import com.stocknews.mutualfund.MutualFundCatalogDtos.Manager;
import com.stocknews.mutualfund.MutualFundCatalogDtos.Returns;
import com.stocknews.mutualfund.MutualFundCatalogDtos.Share;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Turns catalog rows into the short fact lines an analysis prompt shows. Missing values are left out. */
final class MutualFundFacts {
    private static final int TOP_HOLDINGS = 10;
    private static final int TOP_FUNDS = 10;

    private MutualFundFacts() {
    }

    static MutualFundSubject ofFund(FundDetail fund) {
        Returns r = fund.returns();
        StringJoiner lines = new StringJoiner("\n");
        add(lines, "Fund", fund.name() + " (" + fund.planType() + " " + fund.schemeType() + ", scheme code "
                + fund.schemeCode() + ")");
        add(lines, "Fund house", fund.amc().name());
        add(lines, "Category", fund.category().group() + " / " + fund.category().name());
        add(lines, "NAV", join(number(fund.nav()), fund.navDate() == null ? null : "on " + fund.navDate()));
        add(lines, "Assets (crore rupees)", number(fund.aumCrore()));
        add(lines, "Expense ratio %", number(fund.expenseRatio()));
        add(lines, "Benchmark", fund.benchmarkName() != null ? fund.benchmarkName() : fund.benchmark());
        add(lines, "Riskometer", fund.risk());
        add(lines, "Launched", fund.launchDate() == null ? null : fund.launchDate().toString());
        add(lines, "Returns % (1y, 3y, 5y, 10y, since launch)", join(number(r.return1y()), number(r.return3y()),
                number(r.return5y()), number(r.return10y()), number(r.sinceLaunch())));
        add(lines, "Category average returns % (1y, 3y, 5y)", join(number(r.categoryReturn1y()),
                number(r.categoryReturn3y()), number(r.categoryReturn5y())));
        add(lines, "Sharpe, Sortino, alpha, beta, standard deviation", join(number(r.sharpeRatio()),
                number(r.sortinoRatio()), number(r.alpha()), number(r.beta()), number(r.standardDeviation())));
        add(lines, "Portfolio turnover %", number(fund.portfolioTurnover()));
        add(lines, "Exit load", fund.exitLoad());
        add(lines, "Minimum SIP / lumpsum (rupees)", join(number(fund.minSip()), number(fund.minLumpsum())));
        add(lines, "Lock-in", fund.lockIn());
        add(lines, "Managers", fund.managers().isEmpty() ? null
                : fund.managers().stream().map(Manager::name).collect(Collectors.joining(", ")));
        add(lines, "Asset allocation %", shares(fund.assetAllocation()));
        add(lines, "Sector allocation %", shares(fund.sectorAllocation().stream().limit(8).toList()));
        add(lines, "Top holdings % (" + (fund.portfolioDate() == null ? "latest" : fund.portfolioDate()) + ")",
                holdings(fund.holdings()));
        return new MutualFundSubject(SubjectKind.FUND, fund.schemeCode(), fund.name(), fund.category().group(),
                fund.category().name(), fund.amc().name(), lines.toString());
    }

    static MutualFundSubject ofCategory(CategoryRow category, List<FundRow> fundsByAssets) {
        StringJoiner lines = new StringJoiner("\n");
        add(lines, "Category", category.group() + " / " + category.name());
        add(lines, "What it holds", category.helperText());
        add(lines, "Funds in the database", String.valueOf(category.fundCount()));
        add(lines, "Their assets together (crore rupees)", number(category.aumCrore()));
        add(lines, "Average returns % of these funds (1y, 3y, 5y)", join(average(fundsByAssets, FundRow::return1y),
                average(fundsByAssets, FundRow::return3y), average(fundsByAssets, FundRow::return5y)));
        add(lines, "Average expense ratio %", average(fundsByAssets, FundRow::expenseRatio));
        StringJoiner largest = new StringJoiner("; ");
        fundsByAssets.stream().limit(TOP_FUNDS).forEach(fund -> largest.add(fund.name() + " (" + fund.amcName()
                + ", assets " + number(fund.aumCrore()) + ", 1y/3y/5y " + join(number(fund.return1y()),
                number(fund.return3y()), number(fund.return5y())) + ", expense " + number(fund.expenseRatio()) + ")"));
        add(lines, "Largest funds", largest.length() == 0 ? null : largest.toString());
        return new MutualFundSubject(SubjectKind.CATEGORY, category.key(), category.name() + " funds",
                category.group(), category.name(), null, lines.toString());
    }

    private static String holdings(List<Holding> holdings) {
        return holdings.isEmpty() ? null : holdings.stream().limit(TOP_HOLDINGS)
                .map(holding -> holding.companyName() + " " + number(holding.weightPercent()))
                .collect(Collectors.joining(", "));
    }

    private static String shares(List<Share> shares) {
        return shares.isEmpty() ? null
                : shares.stream().map(share -> share.name() + " " + number(share.percent())).collect(Collectors.joining(", "));
    }

    private static String average(List<FundRow> funds, Function<FundRow, BigDecimal> value) {
        List<BigDecimal> values = funds.stream().map(value).filter(Objects::nonNull).toList();
        if (values.isEmpty()) {
            return null;
        }
        BigDecimal total = values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return number(total.divide(BigDecimal.valueOf(values.size()), 2, RoundingMode.HALF_UP));
    }

    /** "2.67", or "n/a" inside a list of values. */
    private static String number(BigDecimal value) {
        return value == null ? "n/a" : value.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static String join(String... values) {
        boolean allMissing = Arrays.stream(values).allMatch(value -> value == null || value.equals("n/a"));
        return allMissing ? null : Arrays.stream(values).filter(Objects::nonNull).collect(Collectors.joining(", "));
    }

    private static void add(StringJoiner lines, String label, String value) {
        if (value != null && !value.isBlank() && !value.equals("n/a")) {
            lines.add("- " + label + ": " + value);
        }
    }
}
