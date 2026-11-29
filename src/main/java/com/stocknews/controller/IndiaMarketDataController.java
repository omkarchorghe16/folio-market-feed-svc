package com.stocknews.controller;

import com.stocknews.dto.IndiaMarketRequest;
import com.stocknews.dto.IndiaMarketResponse;
import com.stocknews.india.market.IndiaMarketDataService;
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
public class IndiaMarketDataController {

    private final IndiaMarketDataService indiaMarketDataService;

    @PostMapping("/india")
    @Operation(summary = "Combined India (NSE) market data",
            description = "Answers at once with saved Upstox and Tapetide data merged into one row per symbol. Stale "
                    + "quotes (and with details=true, profiles and ratios) are refreshed in the background; "
                    + "'refreshing' lists the symbols still in progress, so ask again shortly. Symbols with no data "
                    + "yet are left out; .NS and .BO suffixes are removed.")
    public IndiaMarketResponse getIndiaMarketData(@Valid @RequestBody IndiaMarketRequest request) {
        return indiaMarketDataService.getMarketData(request.symbols(), request.details());
    }
}
