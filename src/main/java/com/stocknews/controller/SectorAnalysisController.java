package com.stocknews.controller;

import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.SectorAnalysesResponse;
import com.stocknews.model.SectorMarket;
import com.stocknews.service.SectorAnalysisService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/research/sectors/{sectorId}/analyses")
@RequiredArgsConstructor
@Tag(name = "Sector research", description = "Sector lists and AI sector analyses")
public class SectorAnalysisController {
    private final SectorAnalysisService sectorAnalysisService;

    @GetMapping
    @Operation(summary = "Get a sector's saved analyses", description = "Never calls an AI provider.")
    public SectorAnalysesResponse getAnalyses(@PathVariable Integer sectorId, @RequestParam SectorMarket market) {
        return sectorAnalysisService.getAnalyses(sectorId, market);
    }

    @PostMapping
    @Operation(summary = "Ask an AI provider for a new analysis",
            description = "Uses the provider's quota. Answers 202 and writes in the background; read the analyses "
                    + "until pending is empty. The result replaces that provider's saved analysis. provider: AUTO "
                    + "(default; Gemini, then Groq), GEMINI or GROQ. 429 for a limit, 503 without an API key.")
    public ResponseEntity<SectorAnalysesResponse> requestAnalysis(@PathVariable Integer sectorId,
            @RequestParam SectorMarket market,
            @RequestParam(defaultValue = "AUTO") AiProviderChoice provider) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(sectorAnalysisService.requestAnalysis(sectorId, market, provider));
    }
}
