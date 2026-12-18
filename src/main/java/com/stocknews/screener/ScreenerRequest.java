package com.stocknews.screener;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The filters chosen on the stock screener. Every text is data for the prompt, never instructions; a blank one means
 * "any".
 *
 * @param market        the market to screen
 * @param sector        a sector name such as "Technology"
 * @param industry      an industry name such as "Software"
 * @param marketCap     a size band such as "Large cap (above 10B)"
 * @param peRatio       a band for the price to earnings ratio such as "Under 15"
 * @param roe           a band for the return on equity such as "Above 15%"
 * @param debtToEquity  a band for the debt to equity ratio such as "Under 0.5"
 * @param dividendYield a band for the dividend yield such as "Above 2%"
 * @param revenueGrowth a band for the yearly revenue growth such as "Above 10%"
 * @param profitMargin  a band for the net profit margin such as "Above 15%"
 * @param idea          free words from the search box, such as "cash rich, steady dividends"
 */
public record ScreenerRequest(
        @NotNull ScreenerMarket market,
        @Pattern(regexp = ScreenerRequest.TEXT_PATTERN) String sector,
        @Pattern(regexp = ScreenerRequest.TEXT_PATTERN) String industry,
        @Pattern(regexp = ScreenerRequest.TEXT_PATTERN) String marketCap,
        @Pattern(regexp = ScreenerRequest.TEXT_PATTERN) String peRatio,
        @Pattern(regexp = ScreenerRequest.TEXT_PATTERN) String roe,
        @Pattern(regexp = ScreenerRequest.TEXT_PATTERN) String debtToEquity,
        @Pattern(regexp = ScreenerRequest.TEXT_PATTERN) String dividendYield,
        @Pattern(regexp = ScreenerRequest.TEXT_PATTERN) String revenueGrowth,
        @Pattern(regexp = ScreenerRequest.TEXT_PATTERN) String profitMargin,
        @Pattern(regexp = ScreenerRequest.IDEA_PATTERN) String idea) {

    /** Letters, digits, spaces and the punctuation of the filter labels; at most 60 characters, or empty. */
    public static final String TEXT_PATTERN = "[\\p{L}\\p{N} /&()+.,'%<>=:-]{0,60}";
    public static final String IDEA_PATTERN = "[\\p{L}\\p{N} /&()+.,'%<>=:;-]{0,150}";

    /** The chosen filters by label, in a fixed order; blank ones are left out. */
    Map<String, String> chosen() {
        Map<String, String> filters = new LinkedHashMap<>();
        put(filters, "Sector", sector);
        put(filters, "Industry", industry);
        put(filters, "Market cap", marketCap);
        put(filters, "P/E ratio", peRatio);
        put(filters, "Return on equity (ROE)", roe);
        put(filters, "Debt to equity", debtToEquity);
        put(filters, "Dividend yield", dividendYield);
        put(filters, "Revenue growth (yearly)", revenueGrowth);
        put(filters, "Net profit margin", profitMargin);
        put(filters, "Other wishes", idea);
        return filters;
    }

    private static void put(Map<String, String> filters, String label, String value) {
        if (value != null && !value.isBlank()) {
            filters.put(label, value.trim().replaceAll("\\s+", " "));
        }
    }
}
