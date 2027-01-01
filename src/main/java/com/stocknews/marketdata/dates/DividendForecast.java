package com.stocknews.marketdata.dates;

import com.stocknews.marketdata.history.PriceHistory.Dividend;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/** When the next dividend is to be expected, from the rhythm of the earlier ones. */
final class DividendForecast {
    private static final int SHORTEST_GAP_DAYS = 20;
    private static final int LONGEST_GAP_DAYS = 400;
    /** Two payments alone show a rhythm only when they are about a year apart. */
    private static final int SHORTEST_YEAR_DAYS = 330;

    private DividendForecast() {
    }

    /** Empty without two payments, without a regular rhythm, or when a payment is overdue: it may have been stopped. */
    static Optional<LocalDate> next(List<Dividend> dividends, LocalDate today) {
        if (dividends.size() < 2) {
            return Optional.empty();
        }
        List<Long> gaps = IntStream.range(1, dividends.size())
                .mapToObj(index -> ChronoUnit.DAYS.between(dividends.get(index - 1).date(), dividends.get(index).date()))
                .sorted().toList();
        long usual = gaps.get(gaps.size() / 2);
        boolean isRegular = gaps.stream().filter(gap -> Math.abs(gap - usual) <= usual / 4).count() * 4 >= gaps.size() * 3L;
        int shortest = gaps.size() == 1 ? SHORTEST_YEAR_DAYS : SHORTEST_GAP_DAYS;
        if (usual < shortest || usual > LONGEST_GAP_DAYS || !isRegular) {
            return Optional.empty();
        }
        return Optional.of(dividends.getLast().date().plusDays(usual)).filter(next -> !next.isBefore(today));
    }
}
