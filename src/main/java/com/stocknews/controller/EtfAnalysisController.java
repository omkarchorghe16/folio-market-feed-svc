package com.stocknews.controller;

import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.EtfAnalysesResponse;
import com.stocknews.dto.EtfAnalysisRequest;
import com.stocknews.etf.EtfAnalysisService;
import com.stocknews.model.SectorMarket;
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
 * AI analyses of single ETFs (such as SPY or NIFTYBEES), written by Gemini or Groq from the editable prompt file
 * research/etf-analysis-prompt.txt. The ETFs themselves are kept by folio-portfolio-api.
 */
@RestController
@RequestMapping("/api/etfs/{market}/analysis")
@Validated
@RequiredArgsConstructor
@Tag(name = "ETFs", description = "AI analyses of single ETFs, saved in table etf_fund_analyses")
public class EtfAnalysisController {
    private static final String MARKET = "(?i)us|india";

    private final EtfAnalysisService etfAnalysisService;

    @GetMapping
    @Operation(summary = "Get an ETF's saved analyses", description = "Never calls an AI provider.")
    public EtfAnalysesResponse getAnalyses(@PathVariable @Pattern(regexp = MARKET) String market,
            @RequestParam @NotBlank @Pattern(regexp = EtfAnalysisRequest.SYMBOL_PATTERN) String symbol) {
        return etfAnalysisService.getAnalyses(toMarket(market), symbol);
    }

    @PostMapping
    @Operation(summary = "Ask an AI provider for a new ETF analysis",
            description = "Uses the provider's quota. Answers 202 and writes in the background; read the analyses "
                    + "until pending is empty. The result replaces that provider's saved analysis. provider: AUTO "
                    + "(default; Gemini, then Groq), GEMINI or GROQ. The body gives the ticker, the name and the "
                    + "names of the user's ETF types it is in. 429 for a limit, 503 without an API key.")
    public ResponseEntity<EtfAnalysesResponse> requestAnalysis(@PathVariable @Pattern(regexp = MARKET) String market,
            @Valid @RequestBody EtfAnalysisRequest request,
            @RequestParam(defaultValue = "AUTO") AiProviderChoice provider) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(etfAnalysisService.requestAnalysis(toMarket(market), request, provider));
    }

    private static SectorMarket toMarket(String market) {
        return SectorMarket.valueOf(market.toUpperCase(Locale.ROOT));
    }
}
