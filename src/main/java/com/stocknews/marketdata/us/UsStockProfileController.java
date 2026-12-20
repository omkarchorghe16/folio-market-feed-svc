package com.stocknews.marketdata.us;

import com.stocknews.marketdata.us.alphavantage.AlphaVantageOverview;
import com.stocknews.marketdata.us.alphavantage.AlphaVantageOverviewResponse;
import com.stocknews.marketdata.us.alphavantage.AlphaVantageOverviewService;
import com.stocknews.marketdata.us.finnhub.FinnhubStockProfile;
import com.stocknews.marketdata.us.finnhub.FinnhubStockProfileResponse;
import com.stocknews.marketdata.us.finnhub.FinnhubStockProfileService;
import com.stocknews.marketdata.us.yahoo.YahooStockProfile;
import com.stocknews.marketdata.us.yahoo.YahooStockProfileResponse;
import com.stocknews.marketdata.us.yahoo.YahooStockProfileService;
import com.stocknews.sector.StockSymbolsRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.List;

@RestController
@RequestMapping("/api/stocks")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Stock Profiles", description = "Fetch and store provider company profiles")
public class UsStockProfileController {
    private final FinnhubStockProfileService finnhubStockProfileService;
    private final YahooStockProfileService yahooStockProfileService;
    private final AlphaVantageOverviewService alphaVantageOverviewService;

    @PostMapping("/finnhub/profiles")
    @Operation(summary = "Fetch Finnhub company profiles", description = "Fetches company profiles and stores them in PostgreSQL.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Profiles fetched and stored"),
            @ApiResponse(responseCode = "400", description = "Invalid symbol list"),
            @ApiResponse(responseCode = "503", description = "Finnhub API key is not configured"),
            @ApiResponse(responseCode = "502", description = "Finnhub request failed")
    })
    public List<FinnhubStockProfileResponse> refreshFinnhubProfiles(@Valid @RequestBody StockSymbolsRequest request) {
        log.info("Received Finnhub stock profile request for {} symbols", request.symbols().size());
        List<FinnhubStockProfile> profiles = finnhubStockProfileService.refreshProfiles(request.symbols());
        log.info("Returned {} Finnhub stock profiles", profiles.size());
        return profiles.stream().map(FinnhubStockProfileResponse::from).toList();
    }

    @PostMapping("/yahoo/profiles")
    @Operation(summary = "Fetch Yahoo Finance company profiles", description = "Fetches business summaries and profile details and stores them in PostgreSQL.")
    public List<YahooStockProfileResponse> refreshYahooProfiles(@Valid @RequestBody StockSymbolsRequest request) {
        log.info("Received Yahoo Finance stock profile request for {} symbols", request.symbols().size());
        List<YahooStockProfile> profiles = yahooStockProfileService.refreshProfiles(request.symbols());
        log.info("Returned {} Yahoo Finance stock profiles", profiles.size());
        return profiles.stream().map(YahooStockProfileResponse::from).toList();
    }

    //TODO this endpoint only working for 1 symbol at a time, due to API Limits.
    @PostMapping("/alphavantage/overview")
    @Operation(summary = "Fetch Alpha Vantage company overviews",
            description = "Calls the Alpha Vantage OVERVIEW function for each symbol and stores the results in PostgreSQL. Provider limits apply: 25 calls per day and 5 calls per minute.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Overviews fetched and stored"),
            @ApiResponse(responseCode = "400", description = "Invalid symbol list"),
            @ApiResponse(responseCode = "429", description = "Provider request quota exceeded"),
            @ApiResponse(responseCode = "503", description = "Alpha Vantage API key is not configured"),
            @ApiResponse(responseCode = "502", description = "Alpha Vantage request failed")
    })
    public List<AlphaVantageOverviewResponse> refreshAlphaVantageOverviews(@Valid @RequestBody StockSymbolsRequest request) {
        log.info("Received Alpha Vantage overview request for {} symbols", request.symbols().size());
        List<AlphaVantageOverview> overviews = alphaVantageOverviewService.refreshOverviews(request.symbols());
        log.info("Returned {} Alpha Vantage overviews", overviews.size());
        return overviews.stream().map(AlphaVantageOverviewResponse::from).toList();
    }

}
