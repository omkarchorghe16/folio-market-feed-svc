package com.stocknews.controller;

import com.stocknews.dto.AiProviderChoice;
import com.stocknews.dto.MutualFundAnalysisDtos.AnalysesResponse;
import com.stocknews.dto.MutualFundAnalysisDtos.SubjectKind;
import com.stocknews.mutualfund.MutualFundAnalysisService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI analyses of a mutual fund category or a fund, written by Gemini or Groq from the editable prompt files
 * research/mf-category-analysis-prompt.txt and research/mf-fund-analysis-prompt.txt, with the catalog's figures as facts.
 */
@RestController
@RequestMapping("/api/mutual-funds/analysis")
@Validated
@RequiredArgsConstructor
@Tag(name = "Mutual funds", description = "AI analyses of mutual fund categories and funds, saved in table mf_analyses")
public class MutualFundAnalysisController {
    /** A category key (lower-case slug) or a scheme code. */
    private static final String KEY = "[a-z0-9-]{1,120}|[0-9A-Za-z]{1,20}";

    private final MutualFundAnalysisService analysisService;

    @GetMapping
    @Operation(summary = "Get a category's or fund's saved analyses", description = "Never calls an AI provider. kind "
            + "is CATEGORY (key: a category key from /api/mutual-funds/groups) or FUND (key: the scheme code).")
    public AnalysesResponse getAnalyses(@RequestParam SubjectKind kind, @RequestParam @Pattern(regexp = KEY) String key) {
        return analysisService.getAnalyses(kind, key);
    }

    @PostMapping
    @Operation(summary = "Ask an AI provider for a new analysis",
            description = "Uses the provider's quota. Answers 202 and writes in the background; read the analyses until "
                    + "pending is empty. provider: AUTO (default; Gemini, then Groq), GEMINI or GROQ. 404 for an unknown "
                    + "subject, 429 for a limit, 503 without an API key.")
    public ResponseEntity<AnalysesResponse> requestAnalysis(@RequestParam SubjectKind kind,
            @RequestParam @Pattern(regexp = KEY) String key,
            @RequestParam(defaultValue = "AUTO") AiProviderChoice provider) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(analysisService.requestAnalysis(kind, key, provider));
    }
}
