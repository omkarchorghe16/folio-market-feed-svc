package com.stocknews.etf;

import com.stocknews.ai.AiProviderChoice;
import com.stocknews.common.model.SectorMarket;
import com.stocknews.etf.EtfSplitDtos.EtfSplitRequest;
import com.stocknews.etf.EtfSplitDtos.EtfSplitsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;

/** How ETFs are spread over company sizes and sectors, estimated by AI. */
@RestController
@RequestMapping("/api/etfs/{market}/splits")
@Validated
@RequiredArgsConstructor
@Tag(name = "ETFs")
public class EtfSplitController {
    private static final String MARKET = "(?i)us|india";

    private final EtfSplitService etfSplitService;

    @GetMapping
    @Operation(summary = "Get the saved size and sector split of ETFs",
            description = "Never calls an AI provider. An ETF without a saved estimate gets one worked out from its saved "
                    + "analysis, when that lists enough of its stocks; others are left out.")
    public EtfSplitsResponse getSplits(@PathVariable @Pattern(regexp = MARKET) String market,
            @RequestParam @NotEmpty @Size(max = 100)
            List<@NotBlank @Pattern(regexp = EtfAnalysisRequest.SYMBOL_PATTERN) String> symbols) {
        return etfSplitService.getSplits(toMarket(market), symbols);
    }

    @PostMapping("/analysis")
    @Operation(summary = "Ask an AI provider for the size and sector split of ETFs",
            description = "Uses the provider's quota: one request for up to 20 ETFs. Waits for the answer, saves it for every "
                    + "user and returns it. An ETF the AI does not know is left out. provider: AUTO (default), or one of them. "
                    + "429 for a limit, 503 without an answer.")
    public EtfSplitsResponse requestSplits(@PathVariable @Pattern(regexp = MARKET) String market,
            @Valid @RequestBody EtfSplitRequest request,
            @RequestParam(defaultValue = "AUTO") AiProviderChoice provider) {
        return etfSplitService.requestSplits(toMarket(market), request.etfs(), provider);
    }

    private static SectorMarket toMarket(String market) {
        return SectorMarket.valueOf(market.toUpperCase(Locale.ROOT));
    }
}
