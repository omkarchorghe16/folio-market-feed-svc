package com.stocknews.controller;

import com.stocknews.model.FinnhubMarketData;
import com.stocknews.us.finnhub.FinnhubMarketDataService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/us/finnhub")
@Validated
@RequiredArgsConstructor
@Tag(name = "US Stocks (Finnhub)", description = "Fallback US prices and ratios from Finnhub, saved to PostgreSQL")
public class FinnhubMarketDataController {

    private final FinnhubMarketDataService finnhubMarketDataService;

    @GetMapping("/market-data/{symbol}")
    @Operation(summary = "Finnhub price of one US symbol, optionally with company details and ratios",
            description = "Prices are reused for 15 minutes, details (details=true) for a day. Calls are spaced a "
                    + "second apart; after a rate limit none is made for a minute and saved rows are returned.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Saved market data"),
            @ApiResponse(responseCode = "204", description = "No price available and nothing saved")})
    public ResponseEntity<FinnhubMarketData> getMarketData(
            @PathVariable @Pattern(regexp = "(?i)[A-Z0-9][A-Z0-9.-]{0,19}") String symbol,
            @RequestParam(defaultValue = "false") boolean details) {
        return finnhubMarketDataService.getMarketData(symbol, details)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
