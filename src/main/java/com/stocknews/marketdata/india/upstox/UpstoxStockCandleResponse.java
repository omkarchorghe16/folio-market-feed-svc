package com.stocknews.marketdata.india.upstox;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

/**
 * One saved UpstoxStockCandle row as the API returns it. A record of its own, built from the entity by {@link #from}, so a new
 * column of the table reaches the web and iOS apps only when it is added here on purpose.
 */
public record UpstoxStockCandleResponse(
        Long id,
        String symbol,
        String exchange,
        String unit,
        Integer interval,
        OffsetDateTime candleTime,
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal close,
        Long volume,
        Long openInterest,
        LocalDateTime createdDate,
        LocalDateTime updatedDate) {

    public static UpstoxStockCandleResponse from(UpstoxStockCandle entity) {
        return new UpstoxStockCandleResponse(
                entity.getId(),
                entity.getSymbol(),
                entity.getExchange(),
                entity.getUnit(),
                entity.getInterval(),
                entity.getCandleTime(),
                entity.getOpen(),
                entity.getHigh(),
                entity.getLow(),
                entity.getClose(),
                entity.getVolume(),
                entity.getOpenInterest(),
                entity.getCreatedDate(),
                entity.getUpdatedDate());
    }
}
