package com.stocknews.controller;

import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.IpoAnalysesResponse;
import com.stocknews.ipo.IpoAnalysisService;
import com.stocknews.model.SectorMarket;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

/** AI analyses of IPOs, written by Gemini or Groq from the editable prompt file research/ipo-analysis-prompt.txt. */
@RestController
@RequestMapping("/api/ipo/{market}/{id}/analysis")
@Validated
@RequiredArgsConstructor
@Tag(name = "IPOs", description = "US IPO calendar (Finnhub), India IPO lists and details (Upstox), AI IPO analyses")
public class IpoAnalysisController {
    private static final String MARKET = "(?i)us|india";
    private static final String ID = "[A-Za-z0-9._-]{1,150}";

    private final IpoAnalysisService ipoAnalysisService;

    @GetMapping
    @Operation(summary = "Get an IPO's saved analyses", description = "Never calls an AI provider or a data provider.")
    public IpoAnalysesResponse getAnalyses(@PathVariable @Pattern(regexp = MARKET) String market,
            @PathVariable @Pattern(regexp = ID) String id) {
        return ipoAnalysisService.getAnalyses(toMarket(market), id);
    }

    @PostMapping
    @Operation(summary = "Ask an AI provider for a new IPO analysis",
            description = "Uses the provider's quota. Answers 202 and writes in the background; read the analyses "
                    + "until pending is empty. The result replaces that provider's saved analysis. provider: AUTO "
                    + "(default; Gemini, then Groq), GEMINI or GROQ. 404 when the IPO is not in the provider's list, "
                    + "429 for a limit, 503 without an API key.")
    public ResponseEntity<IpoAnalysesResponse> requestAnalysis(@PathVariable @Pattern(regexp = MARKET) String market,
            @PathVariable @Pattern(regexp = ID) String id,
            @RequestParam(defaultValue = "AUTO") AiProviderChoice provider) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ipoAnalysisService.requestAnalysis(toMarket(market), id, provider));
    }

    private static SectorMarket toMarket(String market) {
        return SectorMarket.valueOf(market.toUpperCase(Locale.ROOT));
    }
}
