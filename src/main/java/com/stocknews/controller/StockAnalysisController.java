package com.stocknews.controller;

import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.StockAnalysesResponse;
import com.stocknews.dto.StockAnalysisRequest;
import com.stocknews.model.SectorMarket;
import com.stocknews.stock.StockAnalysisService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

/**
 * AI analyses of single stocks (such as AAPL or RELIANCE), written by Gemini or Groq from the editable prompt file
 * research/stock-analysis-prompt.txt, for the AI button of the watchlists' Company description column.
 */
@RestController
@RequestMapping("/api/stocks/{market}/analysis")
@Validated
@RequiredArgsConstructor
@Tag(name = "Stocks", description = "AI analyses of single stocks, saved in table stock_ai_analyses")
public class StockAnalysisController {
    private static final String MARKET = "(?i)us|india";

    private final StockAnalysisService stockAnalysisService;

    @GetMapping
    @Operation(summary = "Get a stock's saved analyses", description = "Never calls an AI provider.")
    public StockAnalysesResponse getAnalyses(@PathVariable @Pattern(regexp = MARKET) String market,
            @RequestParam @NotBlank @Pattern(regexp = StockAnalysisRequest.SYMBOL_PATTERN) String symbol) {
        return stockAnalysisService.getAnalyses(toMarket(market), symbol);
    }

    @PostMapping
    @Operation(summary = "Ask an AI provider for a new stock analysis",
            description = "Uses the provider's quota. Answers 202 and writes in the background; read the analyses "
                    + "until pending is empty. The result replaces that provider's saved analysis. provider: AUTO "
                    + "(default; Gemini, then Groq), GEMINI or GROQ. The body gives the ticker, the company name, "
                    + "sector and industry. 429 for a limit, 503 without an API key.")
    public ResponseEntity<StockAnalysesResponse> requestAnalysis(@PathVariable @Pattern(regexp = MARKET) String market,
            @Valid @RequestBody StockAnalysisRequest request,
            @RequestParam(defaultValue = "AUTO") AiProviderChoice provider) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(stockAnalysisService.requestAnalysis(toMarket(market), request, provider));
    }

    private static SectorMarket toMarket(String market) {
        return SectorMarket.valueOf(market.toUpperCase(Locale.ROOT));
    }
}
