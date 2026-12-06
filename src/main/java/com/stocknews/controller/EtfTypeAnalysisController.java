package com.stocknews.controller;

import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.EtfTypeAnalysesResponse;
import com.stocknews.dto.EtfTypeAnalysisRequest;
import com.stocknews.etf.EtfTypeAnalysisService;
import com.stocknews.model.SectorMarket;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
 * AI analyses of ETF types (such as Nifty 50 or Gold), written by Gemini or Groq from the editable prompt file
 * research/etf-type-analysis-prompt.txt. The ETF types themselves are kept by folio-portfolio-api.
 */
@RestController
@RequestMapping("/api/etf-types/{market}/analysis")
@Validated
@RequiredArgsConstructor
@Tag(name = "ETF types", description = "AI analyses of ETF types, saved in table etf_type_analyses")
public class EtfTypeAnalysisController {
    private static final String MARKET = "(?i)us|india";

    private final EtfTypeAnalysisService etfTypeAnalysisService;

    @GetMapping
    @Operation(summary = "Get an ETF type's saved analyses", description = "Never calls an AI provider.")
    public EtfTypeAnalysesResponse getAnalyses(@PathVariable @Pattern(regexp = MARKET) String market,
            @RequestParam @Pattern(regexp = EtfTypeAnalysisRequest.NAME_PATTERN) String name) {
        return etfTypeAnalysisService.getAnalyses(toMarket(market), name);
    }

    @PostMapping
    @Operation(summary = "Ask an AI provider for a new ETF type analysis",
            description = "Uses the provider's quota. Answers 202 and writes in the background; read the analyses "
                    + "until pending is empty. The result replaces that provider's saved analysis. provider: AUTO "
                    + "(default; Gemini, then Groq), GEMINI or GROQ. The body gives the type's name and the tickers of "
                    + "the ETFs kept in it. 429 for a limit, 503 without an API key.")
    public ResponseEntity<EtfTypeAnalysesResponse> requestAnalysis(@PathVariable @Pattern(regexp = MARKET) String market,
            @Valid @RequestBody EtfTypeAnalysisRequest request,
            @RequestParam(defaultValue = "AUTO") AiProviderChoice provider) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(etfTypeAnalysisService.requestAnalysis(
                toMarket(market), request.name(), request.symbols(), provider));
    }

    private static SectorMarket toMarket(String market) {
        return SectorMarket.valueOf(market.toUpperCase(Locale.ROOT));
    }
}
