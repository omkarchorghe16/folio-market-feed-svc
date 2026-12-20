package com.stocknews.marketdata.india.tapetide;

import com.fasterxml.jackson.annotation.JsonRawValue;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One saved TapetideStockQuote row as the API returns it. A record of its own, built from the entity by {@link #from}, so a new
 * column of the table reaches the web and iOS apps only when it is added here on purpose.
 */
public record TapetideStockQuoteResponse(
        Long id,
        String symbol,
        String name,
        BigDecimal price,
        BigDecimal change,
        BigDecimal changePct,
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal prevClose,
        Long volume,
        BigDecimal peTtm,
        BigDecimal pb,
        BigDecimal high52w,
        BigDecimal low52w,
        String lastTradeDate,
        String priceBasis,
        String providerUpdatedAt,
        @JsonRawValue String rawPayload,
        LocalDateTime createdDate,
        LocalDateTime updatedDate) {

    public static TapetideStockQuoteResponse from(TapetideStockQuote entity) {
        return new TapetideStockQuoteResponse(
                entity.getId(),
                entity.getSymbol(),
                entity.getName(),
                entity.getPrice(),
                entity.getChange(),
                entity.getChangePct(),
                entity.getOpen(),
                entity.getHigh(),
                entity.getLow(),
                entity.getPrevClose(),
                entity.getVolume(),
                entity.getPeTtm(),
                entity.getPb(),
                entity.getHigh52w(),
                entity.getLow52w(),
                entity.getLastTradeDate(),
                entity.getPriceBasis(),
                entity.getProviderUpdatedAt(),
                entity.getRawPayload(),
                entity.getCreatedDate(),
                entity.getUpdatedDate());
    }
}
