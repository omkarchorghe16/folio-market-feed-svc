package com.stocknews.marketdata.us.market;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(description = "US symbols to return combined market data for")
public record UsMarketRequest(
        @Schema(description = "US ticker symbols, for example AAPL or BRK-B")
        @NotEmpty @Size(max = 500) List<@NotBlank @Pattern(regexp = "(?i)[A-Z0-9][A-Z0-9.-]{0,19}") String> symbols,
        @Schema(description = "Also refresh company details and ratios, not only prices")
        boolean details
) {
}
