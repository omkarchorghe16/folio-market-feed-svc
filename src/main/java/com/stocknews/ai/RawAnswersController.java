package com.stocknews.ai;

import com.stocknews.common.exception.ResearchRejectedException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/** The provider's own answer behind a saved analysis. Administrators only (AdminOnlyFilter). */
@RestController
@RequestMapping("/api/ai/raw")
@Tag(name = "AI providers", description = "Which providers are switched on, and the admin's switches and Claude model choice.")
public class RawAnswersController {
    private final RawAnswers answers;

    public RawAnswersController(RawAnswers answers) {
        this.answers = answers;
    }

    public record RawResponse(AiProvider provider, Instant generatedAt, List<RawAnswers.Part> parts) {
    }

    @GetMapping
    @Operation(summary = "What the provider returned for one saved analysis",
            description = "Admin only. kind is stock, etf, etf-type, sector, crypto, ipo, mutual-fund or screener; provider and "
                    + "generatedAt are those of the analysis. 404 for an analysis written before answers were kept.")
    public RawResponse raw(@RequestParam String kind, @RequestParam AiProvider provider,
            @RequestParam Instant generatedAt) {
        return answers.find(kind, provider, generatedAt)
                .map(parts -> new RawResponse(provider, generatedAt, parts))
                .orElseThrow(() -> new ResearchRejectedException(HttpStatus.NOT_FOUND,
                        "The raw response was not kept for this analysis. Press Fetch new to write one with it."));
    }
}
