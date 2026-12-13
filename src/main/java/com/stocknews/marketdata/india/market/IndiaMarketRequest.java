package com.stocknews.marketdata.india.market;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(description = "NSE symbols to return combined market data for")
public record IndiaMarketRequest(
        @Schema(description = "NSE symbols, with or without .NS, for example RELIANCE or M&M")
        @NotEmpty List<@NotBlank @Pattern(regexp = "(?i)[A-Z0-9][A-Z0-9&._-]{0,29}") String> symbols,
        @Schema(description = "Also refresh company profiles and ratios, not only prices")
        boolean details
) {
}
