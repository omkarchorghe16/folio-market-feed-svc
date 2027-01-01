package com.stocknews.marketdata.dates;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

@Schema(description = "A day that matters to who holds the stock. detail: what the exchange announced, or null. isExpected: "
        + "worked out from earlier payments, not announced")
public record StockDate(Kind kind, LocalDate date, String detail, boolean isExpected) {

    /** EX_DIVIDEND: who buys on or after this day does not get the payment. MEETING: the board meets on something else. */
    public enum Kind { RESULTS, EX_DIVIDEND, BONUS, SPLIT, MEETING, OTHER }
}
