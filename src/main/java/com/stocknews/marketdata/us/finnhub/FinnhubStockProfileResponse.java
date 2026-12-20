package com.stocknews.marketdata.us.finnhub;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One saved FinnhubStockProfile row as the API returns it. A record of its own, built from the entity by {@link #from}, so a new
 * column of the table reaches the web and iOS apps only when it is added here on purpose.
 */
public record FinnhubStockProfileResponse(
        Long id,
        String symbol,
        String name,
        String country,
        String currency,
        String exchange,
        String ipoDate,
        BigDecimal marketCapitalization,
        BigDecimal shareOutstanding,
        String logo,
        String phone,
        String website,
        String industry,
        String rawPayload,
        LocalDateTime updatedAt) {

    public static FinnhubStockProfileResponse from(FinnhubStockProfile entity) {
        return new FinnhubStockProfileResponse(
                entity.getId(),
                entity.getSymbol(),
                entity.getName(),
                entity.getCountry(),
                entity.getCurrency(),
                entity.getExchange(),
                entity.getIpoDate(),
                entity.getMarketCapitalization(),
                entity.getShareOutstanding(),
                entity.getLogo(),
                entity.getPhone(),
                entity.getWebsite(),
                entity.getIndustry(),
                entity.getRawPayload(),
                entity.getUpdatedAt());
    }
}
