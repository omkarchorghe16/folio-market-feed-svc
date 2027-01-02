package com.stocknews.marketdata.prices;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "The last saved price of one symbol")
public record SavedPrice(
        String symbol,
        @Schema(description = "In the currency of the market (USD or INR)") BigDecimal price,
        @Schema(description = "Change from the previous close, in percent; missing when not known") BigDecimal changePercentage,
        @Schema(description = "The trading day of the price, in the time of the exchange") LocalDate priceDate) {
}
