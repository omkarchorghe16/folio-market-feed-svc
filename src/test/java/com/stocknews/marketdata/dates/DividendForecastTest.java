package com.stocknews.marketdata.dates;

import com.stocknews.marketdata.history.PriceHistory.Dividend;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class DividendForecastTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 31);

    private static List<Dividend> paid(String... days) {
        return Stream.of(days).map(day -> new Dividend(LocalDate.parse(day), BigDecimal.ONE)).toList();
    }

    @Test
    void addsTheUsualGapToTheLastPayment() {
        assertThat(DividendForecast.next(paid("2026-02-09", "2026-05-11", "2026-08-10", "2026-11-09"), TODAY))
                .contains(LocalDate.of(2027, 2, 8));
        assertThat(DividendForecast.next(paid("2025-03-01", "2026-03-01"), TODAY)).contains(LocalDate.of(2027, 3, 1));
    }

    @Test
    void expectsNothingWithoutARhythmOrWhenAPaymentIsOverdue() {
        assertThat(DividendForecast.next(paid("2026-11-09"), TODAY)).isEmpty();
        // Ten months apart: nobody knows whether that is the rhythm.
        assertThat(DividendForecast.next(paid("2025-08-14", "2026-06-05"), TODAY)).isEmpty();
        assertThat(DividendForecast.next(paid("2025-01-01", "2025-02-01", "2025-12-01", "2026-11-15"), TODAY)).isEmpty();
        assertThat(DividendForecast.next(paid("2025-11-10", "2026-02-09", "2026-05-11"), TODAY)).isEmpty();
    }
}
