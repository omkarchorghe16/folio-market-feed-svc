package com.stocknews.marketdata.us.alphavantage;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One saved AlphaVantageOverview row as the API returns it. A record of its own, built from the entity by {@link #from}, so a new
 * column of the table reaches the web and iOS apps only when it is added here on purpose.
 */
public record AlphaVantageOverviewResponse(
        Long id,
        String symbol,
        String name,
        String exchange,
        String currency,
        String country,
        String sector,
        String industry,
        BigDecimal marketCapitalization,
        BigDecimal ebitda,
        BigDecimal peRatio,
        BigDecimal pegRatio,
        BigDecimal bookValue,
        BigDecimal dividendPerShare,
        BigDecimal dividendYield,
        BigDecimal eps,
        BigDecimal profitMargin,
        BigDecimal operatingMarginTtm,
        BigDecimal returnOnAssetsTtm,
        BigDecimal returnOnEquityTtm,
        BigDecimal revenueTtm,
        BigDecimal grossProfitTtm,
        String description,
        String rawPayload,
        LocalDateTime updatedAt) {

    public static AlphaVantageOverviewResponse from(AlphaVantageOverview entity) {
        return new AlphaVantageOverviewResponse(
                entity.getId(),
                entity.getSymbol(),
                entity.getName(),
                entity.getExchange(),
                entity.getCurrency(),
                entity.getCountry(),
                entity.getSector(),
                entity.getIndustry(),
                entity.getMarketCapitalization(),
                entity.getEbitda(),
                entity.getPeRatio(),
                entity.getPegRatio(),
                entity.getBookValue(),
                entity.getDividendPerShare(),
                entity.getDividendYield(),
                entity.getEps(),
                entity.getProfitMargin(),
                entity.getOperatingMarginTtm(),
                entity.getReturnOnAssetsTtm(),
                entity.getReturnOnEquityTtm(),
                entity.getRevenueTtm(),
                entity.getGrossProfitTtm(),
                entity.getDescription(),
                entity.getRawPayload(),
                entity.getUpdatedAt());
    }
}
