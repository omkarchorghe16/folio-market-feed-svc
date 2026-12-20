package com.stocknews.marketdata.us.yahoo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One saved YahooStockProfile row as the API returns it. A record of its own, built from the entity by {@link #from}, so a new
 * column of the table reaches the web and iOS apps only when it is added here on purpose.
 */
public record YahooStockProfileResponse(
        Long id,
        String symbol,
        String name,
        String country,
        String city,
        String state,
        String address,
        String postalCode,
        String phone,
        String website,
        String sector,
        String industry,
        Long fullTimeEmployees,
        String currency,
        BigDecimal marketCapitalization,
        String businessSummary,
        String rawPayload,
        LocalDateTime updatedAt) {

    public static YahooStockProfileResponse from(YahooStockProfile entity) {
        return new YahooStockProfileResponse(
                entity.getId(),
                entity.getSymbol(),
                entity.getName(),
                entity.getCountry(),
                entity.getCity(),
                entity.getState(),
                entity.getAddress(),
                entity.getPostalCode(),
                entity.getPhone(),
                entity.getWebsite(),
                entity.getSector(),
                entity.getIndustry(),
                entity.getFullTimeEmployees(),
                entity.getCurrency(),
                entity.getMarketCapitalization(),
                entity.getBusinessSummary(),
                entity.getRawPayload(),
                entity.getUpdatedAt());
    }
}
