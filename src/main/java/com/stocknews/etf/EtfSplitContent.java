package com.stocknews.etf;

import com.stocknews.ai.StockRow;
import com.stocknews.etf.EtfAnalysisContent.Weight;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A checked split of an ETF, as it is saved. The percents of each list add up to 100. */
record EtfSplitContent(List<Weight> sizes, List<Weight> sectors) {
    private static final Set<String> SIZES = Set.of("LARGE", "MID", "SMALL");
    /** With less of the fund than this, the known part says too little about the whole. */
    private static final double ENOUGH_PERCENT = 60;

    /** Empty when either list says too little about the fund. */
    static Optional<EtfSplitContent> of(List<Weight> sizes, List<Weight> sectors) {
        List<Weight> checkedSizes = toWhole(nullToEmpty(sizes).stream().filter(Objects::nonNull)
                .filter(weight -> weight.name() != null)
                .map(weight -> new Weight(weight.name().strip().toUpperCase(Locale.ROOT), weight.percent()))
                .filter(weight -> SIZES.contains(weight.name())).toList());
        List<Weight> checkedSectors = toWhole(nullToEmpty(sectors));
        return checkedSizes.isEmpty() || checkedSectors.isEmpty() ? Optional.empty()
                : Optional.of(new EtfSplitContent(checkedSizes, checkedSectors));
    }

    /** From the saved analysis of an ETF, which lists its main stocks with size and weight. Costs no request. */
    static Optional<EtfSplitContent> of(EtfAnalysisContent analysis) {
        List<StockRow> stocks = nullToEmpty(analysis.stocks());
        List<Weight> ofStocks = stocks.stream().map(stock -> new Weight(stock.sector(), stock.weightPercent())).toList();
        List<Weight> sizes = stocks.stream().map(stock -> new Weight(stock.capSize(), stock.weightPercent())).toList();
        return of(sizes, toWhole(nullToEmpty(analysis.sectors())).isEmpty() ? ofStocks : analysis.sectors());
    }

    /** The same names together, scaled to 100; empty when they cover too little or far more than a whole fund. */
    private static List<Weight> toWhole(List<Weight> weights) {
        Map<String, Double> byName = new LinkedHashMap<>();
        for (Weight weight : weights) {
            if (weight != null && weight.name() != null && !weight.name().isBlank() && weight.percent() != null
                    && weight.percent() > 0) {
                byName.merge(weight.name().strip(), weight.percent(), Double::sum);
            }
        }
        double total = byName.values().stream().mapToDouble(Double::doubleValue).sum();
        if (total < ENOUGH_PERCENT || total > 200 - ENOUGH_PERCENT) {
            return List.of();
        }
        return byName.entrySet().stream().map(entry -> new Weight(entry.getKey(), entry.getValue() / total * 100)).toList();
    }

    private static <T> List<T> nullToEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }
}
