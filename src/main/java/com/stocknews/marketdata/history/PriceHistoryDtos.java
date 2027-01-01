package com.stocknews.marketdata.history;

import com.stocknews.marketdata.history.PriceHistory.WeekClose;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public final class PriceHistoryDtos {
    private PriceHistoryDtos() {
    }

    @Schema(description = "Symbols of one market; INDEX is its main index (S&P 500 or Nifty 50)")
    public record SymbolsRequest(
            @NotEmpty @Size(max = 500) List<@NotBlank @Pattern(regexp = "(?i)[A-Z0-9][A-Z0-9&._-]{0,29}") String> symbols) {
    }

    @Schema(description = "Weekly closing prices of two years, oldest first; empty when none are known. Corrected for "
            + "splits, without dividends")
    public record PriceHistoryItem(String symbol, List<WeekClose> closes) {
    }

    public record PriceHistoryResponse(
            @Schema(description = "One row per symbol, in request order") List<PriceHistoryItem> rows,
            @Schema(description = "Symbols being read in the background; ask again shortly") List<String> refreshing) {
    }
}
