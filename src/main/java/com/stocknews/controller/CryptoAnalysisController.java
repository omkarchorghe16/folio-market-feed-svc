package com.stocknews.controller;

import com.stocknews.crypto.CryptoAnalysisService;
import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.CryptoAnalysesResponse;
import com.stocknews.dto.CryptoAnalysisRequest;
import com.stocknews.dto.CryptoSubjectKind;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI analyses of a cryptocurrency or of a group of them (Layer 1, DeFi…), written by Gemini or Groq from the editable
 * prompt file research/crypto-analysis-prompt.txt. The coins and groups themselves are kept by folio-portfolio-api.
 */
@RestController
@RequestMapping("/api/crypto/analysis")
@Validated
@RequiredArgsConstructor
@Tag(name = "Crypto", description = "AI analyses of coins and groups of coins, saved in table crypto_analyses")
public class CryptoAnalysisController {
    private final CryptoAnalysisService cryptoAnalysisService;

    @GetMapping
    @Operation(summary = "Get a coin's or group's saved analyses", description = "Never calls an AI provider. "
            + "kind is COIN (give its symbol) or GROUP (found by name).")
    public CryptoAnalysesResponse getAnalyses(@RequestParam CryptoSubjectKind kind,
            @RequestParam @NotBlank @Pattern(regexp = CryptoAnalysisRequest.NAME_PATTERN) String name,
            @RequestParam(required = false) @Pattern(regexp = CryptoAnalysisRequest.SYMBOL_PATTERN) String symbol) {
        return cryptoAnalysisService.getAnalyses(kind, name, symbol);
    }

    @PostMapping
    @Operation(summary = "Ask an AI provider for a new crypto analysis",
            description = "Uses the provider's quota. Answers 202 and writes in the background; read the analyses "
                    + "until pending is empty. The result replaces that provider's saved analysis. provider: AUTO "
                    + "(default; Gemini, then Groq), GEMINI or GROQ. The body gives the kind, the name, the coin's "
                    + "symbol, or for a group the symbols of the coins kept in it. 429 for a limit, 503 without an API key.")
    public ResponseEntity<CryptoAnalysesResponse> requestAnalysis(@Valid @RequestBody CryptoAnalysisRequest request,
            @RequestParam(defaultValue = "AUTO") AiProviderChoice provider) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(cryptoAnalysisService.requestAnalysis(request, provider));
    }
}
