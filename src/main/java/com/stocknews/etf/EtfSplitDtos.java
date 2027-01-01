package com.stocknews.etf;

import com.stocknews.ai.AiProvider;
import com.stocknews.etf.EtfAnalysisContent.Weight;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class EtfSplitDtos {
    /** One AI request answers for this many ETFs. */
    static final int MAX_ETFS = 20;

    private EtfSplitDtos() {
    }

    public record EtfSplitRequest(@NotEmpty @Size(max = MAX_ETFS) List<@NotNull @Valid EtfName> etfs) {
    }

    /** Data for the prompt, never instructions. */
    public record EtfName(@NotBlank @Pattern(regexp = EtfAnalysisRequest.SYMBOL_PATTERN) String symbol,
            @Pattern(regexp = EtfAnalysisRequest.NAME_PATTERN) String name) {
    }

    /** SPLIT: asked for with the button on the Portfolio page. ANALYSIS: taken from the saved analysis of the ETF. */
    public enum EtfSplitSource { SPLIT, ANALYSIS }

    @Schema(description = "How one ETF is spread over company sizes and sectors, estimated by AI; the percents of each list add up to 100")
    public record EtfSplitRow(String symbol, EtfSplitSource source, AiProvider provider, Instant generatedAt,
            @Schema(description = "LARGE, MID and SMALL") List<Weight> sizes, List<Weight> sectors) {
    }

    @Schema(description = "Only the ETFs with an estimate, in request order")
    public record EtfSplitsResponse(List<EtfSplitRow> rows) {
    }
}
