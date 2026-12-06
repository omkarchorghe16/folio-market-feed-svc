package com.stocknews.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One IPO of the US calendar (Finnhub) or the India list (Upstox). A value the provider does not give is left out. */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "One IPO. offerSize is in full currency units (USD, or INR converted from crores).")
public record IpoListing(
        String market,
        String id,
        String symbol,
        String name,
        @Schema(description = "US: expected, priced, filed or withdrawn. India: upcoming, open, closed or listed.")
        String status,
        String exchange,
        String industry,
        @Schema(description = "India only: regular (mainboard) or sme")
        String issueType,
        @Schema(description = "US: the expected pricing date. India: the day bidding opens.")
        LocalDate date,
        @Schema(description = "India only: the day bidding closes")
        LocalDate endDate,
        BigDecimal priceLow,
        BigDecimal priceHigh,
        Long shares,
        BigDecimal offerSize,
        String currency,
        @Schema(description = "India only: how many times the issue is subscribed")
        BigDecimal subscription,
        String isin
) {
}
