package com.stocknews.marketdata;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "One market data value with the provider it came from and when that provider's row was saved")
public record MarketValue<T>(T value, String source, Instant asOf) {
}
