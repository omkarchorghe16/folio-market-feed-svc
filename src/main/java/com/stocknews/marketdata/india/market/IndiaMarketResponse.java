package com.stocknews.marketdata.india.market;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public record IndiaMarketResponse(
        @Schema(description = "Symbols with data, in request order")
        List<IndiaMarketRow> rows,
        @Schema(description = "Symbols being refreshed in the background; ask again shortly for newer values")
        List<String> refreshing
) {
}
