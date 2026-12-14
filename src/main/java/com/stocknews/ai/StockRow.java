package com.stocknews.ai;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * One stock of a sector or an ETF, with its weight there and a few fundamentals. All of it is an AI estimate from
 * training data. capSize is LARGE, MID, SMALL or empty; weightPercent is null when the model cannot estimate it; the
 * fundamentals are short texts with their units.
 */
public record StockRow(String name, String symbol, String capSize, String sector, Double weightPercent,
        String marketCap, String peRatio, String returnOnEquity, String revenueGrowth, String dividendYield) {

    private static final Set<String> CAP_SIZES = Set.of("LARGE", "MID", "SMALL");

    /** The rows that name a company, with an unknown size or an impossible weight left empty; never null. */
    public static List<StockRow> clean(List<StockRow> rows) {
        if (rows == null) {
            return List.of();
        }
        return rows.stream()
                .filter(Objects::nonNull)
                .filter(row -> !isBlank(row.name()) || !isBlank(row.symbol()))
                .map(StockRow::withCheckedValues)
                .toList();
    }

    private StockRow withCheckedValues() {
        String size = capSize == null ? "" : capSize.trim().toUpperCase(Locale.ROOT);
        Double weight = weightPercent != null && weightPercent >= 0 && weightPercent <= 100 ? weightPercent : null;
        return new StockRow(name, symbol, CAP_SIZES.contains(size) ? size : "", sector, weight, marketCap, peRatio,
                returnOnEquity, revenueGrowth, dividendYield);
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
