package com.stocknews.marketdata.india.upstox;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One saved UpstoxStockQuote row as the API returns it. A record of its own, built from the entity by {@link #from}, so a new
 * column of the table reaches the web and iOS apps only when it is added here on purpose.
 */
public record UpstoxStockQuoteResponse(
        Long id,
        String symbol,
        String exchange,
        String name,
        String isin,
        String instrumentKey,
        BigDecimal lastPrice,
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal close,
        BigDecimal netChange,
        Long volume,
        BigDecimal averagePrice,
        BigDecimal lowerCircuitLimit,
        BigDecimal upperCircuitLimit,
        String quoteTimestamp,
        LocalDateTime createdDate,
        LocalDateTime updatedDate) {

    public static UpstoxStockQuoteResponse from(UpstoxStockQuote entity) {
        return new UpstoxStockQuoteResponse(
                entity.getId(),
                entity.getSymbol(),
                entity.getExchange(),
                entity.getName(),
                entity.getIsin(),
                entity.getInstrumentKey(),
                entity.getLastPrice(),
                entity.getOpen(),
                entity.getHigh(),
                entity.getLow(),
                entity.getClose(),
                entity.getNetChange(),
                entity.getVolume(),
                entity.getAveragePrice(),
                entity.getLowerCircuitLimit(),
                entity.getUpperCircuitLimit(),
                entity.getQuoteTimestamp(),
                entity.getCreatedDate(),
                entity.getUpdatedDate());
    }
}
