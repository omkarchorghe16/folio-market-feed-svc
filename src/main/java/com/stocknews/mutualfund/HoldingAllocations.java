package com.stocknews.mutualfund;

import com.stocknews.mutualfund.MutualFundCatalogDtos.Share;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/** Sector and asset allocation added up from a fund's holdings, largest first. */
public final class HoldingAllocations {
    static final String EQUITY = "Equity";
    static final String OTHER = "Other";

    private HoldingAllocations() {
    }

    public static List<Share> bySector(List<MfHolding> holdings) {
        return sum(holdings, holding -> blankToOther(holding.getSectorName()));
    }

    public static List<Share> byAssetClass(List<MfHolding> holdings) {
        return sum(holdings, holding -> assetClassOf(holding.getNatureName()));
    }

    /** EQUITY becomes Equity, DEBT Debt, CASH Cash; anything else (OTHERS, missing) Other. */
    public static String assetClassOf(String nature) {
        if (nature == null) {
            return OTHER;
        }
        return switch (nature.trim().toUpperCase(Locale.ROOT)) {
            case "EQUITY" -> EQUITY;
            case "DEBT" -> "Debt";
            case "CASH" -> "Cash";
            default -> OTHER;
        };
    }

    private static List<Share> sum(List<MfHolding> holdings, Function<MfHolding, String> keyOf) {
        Map<String, BigDecimal> totals = new LinkedHashMap<>();
        for (MfHolding holding : holdings) {
            if (holding.getWeightPercent() != null) {
                totals.merge(keyOf.apply(holding), holding.getWeightPercent(), BigDecimal::add);
            }
        }
        return totals.entrySet().stream()
                .map(entry -> new Share(entry.getKey(), entry.getValue().setScale(2, RoundingMode.HALF_UP)))
                .sorted(Comparator.comparing(Share::percent).reversed())
                .toList();
    }

    private static String blankToOther(String text) {
        return text == null || text.isBlank() ? OTHER : text.trim();
    }
}
