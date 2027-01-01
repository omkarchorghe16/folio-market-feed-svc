package com.stocknews.marketdata.dates;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public final class StockDatesDtos {
    private StockDatesDtos() {
    }

    @Schema(description = "The coming dates of one stock, soonest first. isKnown: false when they could not be read yet, so an "
            + "empty list does not mean that there are none")
    public record StockDatesItem(String symbol, boolean isKnown, List<StockDate> dates) {
    }

    public record StockDatesResponse(
            @Schema(description = "One row per symbol, in request order") List<StockDatesItem> rows,
            @Schema(description = "Symbols being read in the background; ask again shortly") List<String> refreshing) {
    }
}
