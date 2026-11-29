package com.stocknews.controller;

import com.stocknews.dto.UsMarketRequest;
import com.stocknews.dto.UsMarketResponse;
import com.stocknews.us.market.UsMarketDataService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/market")
@RequiredArgsConstructor
@Tag(name = "Market data", description = "Combined market data from all providers, with source and age per value")
public class UsMarketDataController {

    private final UsMarketDataService usMarketDataService;

    @PostMapping("/us")
    @Operation(summary = "Combined US market data",
            description = "Answers at once with saved Finnhub and FMP data merged into one row per symbol. Stale "
                    + "prices (and with details=true, ratios and profiles) are refreshed in the background; "
                    + "'refreshing' lists the symbols still in progress, so ask again shortly. Symbols with no data "
                    + "yet are left out; .NS and .BO tickers are ignored.")
    public UsMarketResponse getUsMarketData(@Valid @RequestBody UsMarketRequest request) {
        return usMarketDataService.getMarketData(request.symbols(), request.details());
    }
}
