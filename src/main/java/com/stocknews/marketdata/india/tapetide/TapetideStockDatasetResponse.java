package com.stocknews.marketdata.india.tapetide;

import com.fasterxml.jackson.annotation.JsonRawValue;
import java.time.LocalDateTime;

/**
 * One saved TapetideStockDataset row as the API returns it. A record of its own, built from the entity by {@link #from}, so a new
 * column of the table reaches the web and iOS apps only when it is added here on purpose.
 */
public record TapetideStockDatasetResponse(
        Long id,
        String symbol,
        String dataset,
        String requestParams,
        @JsonRawValue String payload,
        LocalDateTime createdDate,
        LocalDateTime updatedDate) {

    public static TapetideStockDatasetResponse from(TapetideStockDataset entity) {
        return new TapetideStockDatasetResponse(
                entity.getId(),
                entity.getSymbol(),
                entity.getDataset(),
                entity.getRequestParams(),
                entity.getPayload(),
                entity.getCreatedDate(),
                entity.getUpdatedDate());
    }
}
