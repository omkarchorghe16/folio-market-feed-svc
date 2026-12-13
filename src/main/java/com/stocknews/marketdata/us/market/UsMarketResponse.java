package com.stocknews.marketdata.us.market;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public record UsMarketResponse(
        @Schema(description = "Symbols with data, in request order")
        List<UsMarketRow> rows,
        @Schema(description = "Symbols being refreshed in the background; ask again shortly for newer values")
        List<String> refreshing
) {
}
