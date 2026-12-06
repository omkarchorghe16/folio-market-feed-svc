package com.stocknews.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.LocalDate;

/** What Finnhub knows about a US IPO's symbol: the company profile and the latest quote. Missing values are left out. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record UsIpoDetail(
        String symbol,
        String name,
        String website,
        String logo,
        String country,
        String industry,
        LocalDate ipoDate,
        @io.swagger.v3.oas.annotations.media.Schema(description = "Millions of USD")
        BigDecimal marketCapitalization,
        BigDecimal currentPrice,
        BigDecimal change,
        BigDecimal changePercentage,
        BigDecimal previousClose
) {
}
