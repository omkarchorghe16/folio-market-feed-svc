package com.stocknews.latest;

import com.stocknews.common.model.SectorMarket;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/analyses/latest")
@Validated
@RequiredArgsConstructor
@Tag(name = "Latest analyses", description = "The newest saved AI analyses of a page, for its default view")
public class LatestAnalysisController {
    private final LatestAnalysisService latestAnalysisService;

    @GetMapping
    @Operation(summary = "The newest saved analyses of a page",
            description = "Newest first, each subject once, with the verdict and the summary. Never calls an AI provider.")
    public List<LatestAnalysis> listLatestAnalyses(
            @Parameter(description = "ETFS (types and ETFs), CRYPTO (coins and groups), IPOS or SECTORS (sectors and industries)")
            @RequestParam AnalysisArea area,
            @Parameter(description = "US or INDIA; not used for CRYPTO") @RequestParam(defaultValue = "US") SectorMarket market,
            @Parameter(description = "How many, 1 to 20") @RequestParam(defaultValue = "6") @Min(1) @Max(20) int limit) {
        return latestAnalysisService.listLatestAnalyses(area, market, limit);
    }
}
