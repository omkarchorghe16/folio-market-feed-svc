package com.stocknews.marketdata.history;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Two years of one symbol: its weekly closing prices and its dividends, both oldest first. */
public record PriceHistory(List<WeekClose> closes, List<Dividend> dividends) {

    /** The closing price of a week, corrected for splits but not for dividends. */
    public record WeekClose(LocalDate date, BigDecimal close) {
    }

    /** date is the ex-dividend day: who buys on or after it does not get this payment. */
    public record Dividend(LocalDate date, BigDecimal amount) {
    }
}
