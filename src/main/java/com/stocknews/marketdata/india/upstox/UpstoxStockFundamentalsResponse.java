package com.stocknews.marketdata.india.upstox;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One saved UpstoxStockFundamentals row as the API returns it. A record of its own, built from the entity by {@link #from}, so a new
 * column of the table reaches the web and iOS apps only when it is added here on purpose.
 */
public record UpstoxStockFundamentalsResponse(
        Long id,
        String symbol,
        String isin,
        String sector,
        String companyProfile,
        BigDecimal peRatio,
        BigDecimal priceToBook,
        BigDecimal roe,
        BigDecimal roa,
        BigDecimal roce,
        BigDecimal evToEbitda,
        BigDecimal quickRatio,
        LocalDateTime createdDate,
        LocalDateTime updatedDate) {

    public static UpstoxStockFundamentalsResponse from(UpstoxStockFundamentals entity) {
        return new UpstoxStockFundamentalsResponse(
                entity.getId(),
                entity.getSymbol(),
                entity.getIsin(),
                entity.getSector(),
                entity.getCompanyProfile(),
                entity.getPeRatio(),
                entity.getPriceToBook(),
                entity.getRoe(),
                entity.getRoa(),
                entity.getRoce(),
                entity.getEvToEbitda(),
                entity.getQuickRatio(),
                entity.getCreatedDate(),
                entity.getUpdatedDate());
    }
}
