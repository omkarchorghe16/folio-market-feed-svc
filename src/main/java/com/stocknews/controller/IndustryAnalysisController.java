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
@RequestMapping("/api/research/sectors/{sectorId}/industries/{industryId}/analyses")
@RequiredArgsConstructor
@Tag(name = "Sector research", description = "Sector lists and AI sector analyses")
public class IndustryAnalysisController {
    private final SectorAnalysisService sectorAnalysisService;

    @GetMapping
    @Operation(summary = "Get an industry's saved analyses", description = "Never calls an AI provider.")
    public SectorAnalysesResponse getIndustryAnalyses(@PathVariable Integer sectorId,
            @PathVariable Integer industryId, @RequestParam SectorMarket market) {
        return sectorAnalysisService.getIndustryAnalyses(sectorId, industryId, market);
    }

    @PostMapping
    @Operation(summary = "Ask an AI provider for a new industry analysis",
            description = "Like the sector request; Gemini makes two requests (no outlook sections).")
    public ResponseEntity<SectorAnalysesResponse> requestIndustryAnalysis(@PathVariable Integer sectorId,
            @PathVariable Integer industryId, @RequestParam SectorMarket market,
            @RequestParam(defaultValue = "AUTO") AiProviderChoice provider) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(sectorAnalysisService.requestIndustryAnalysis(sectorId, industryId, market, provider));
    }
}
