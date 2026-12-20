package com.stocknews.marketdata.us.finnhub;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One saved FinnhubMarketData row as the API returns it. A record of its own, built from the entity by {@link #from}, so a new
 * column of the table reaches the web and iOS apps only when it is added here on purpose.
 */
public record FinnhubMarketDataResponse(
        Long id,
        String symbol,
        BigDecimal price,
        BigDecimal change,
        BigDecimal changePercentage,
        BigDecimal open,
        BigDecimal dayHigh,
        BigDecimal dayLow,
        BigDecimal previousClose,
        Long quoteTime,
        String companyName,
        String exchange,
        String industry,
        String currency,
        String website,
        BigDecimal marketCap,
        BigDecimal peRatio,
        BigDecimal eps,
        BigDecimal beta,
        BigDecimal week52High,
        BigDecimal week52Low,
        LocalDateTime detailsUpdatedDate,
        LocalDateTime createdDate,
        LocalDateTime updatedDate) {

    public static FinnhubMarketDataResponse from(FinnhubMarketData entity) {
        return new FinnhubMarketDataResponse(
                entity.getId(),
                entity.getSymbol(),
                entity.getPrice(),
                entity.getChange(),
                entity.getChangePercentage(),
                entity.getOpen(),
                entity.getDayHigh(),
                entity.getDayLow(),
                entity.getPreviousClose(),
                entity.getQuoteTime(),
                entity.getCompanyName(),
                entity.getExchange(),
                entity.getIndustry(),
                entity.getCurrency(),
                entity.getWebsite(),
                entity.getMarketCap(),
                entity.getPeRatio(),
                entity.getEps(),
                entity.getBeta(),
                entity.getWeek52High(),
                entity.getWeek52Low(),
                entity.getDetailsUpdatedDate(),
                entity.getCreatedDate(),
                entity.getUpdatedDate());
    }
}
