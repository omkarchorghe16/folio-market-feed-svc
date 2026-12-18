package com.stocknews.screener;

import com.stocknews.ai.AiProviderChoice;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The stock screener: Gemini or Groq lists stocks that fit the filters chosen on the page, from the editable prompt
 * file research/prompts/screener-prompt.txt.
 */
@RestController
@RequestMapping("/api/screener")
@Validated
@RequiredArgsConstructor
@Tag(name = "Screener", description = "AI stock screens, saved in table screener_results")
public class ScreenerController {
    private final ScreenerService screenerService;

    @PostMapping("/saved")
    @Operation(summary = "Get the saved screens of these filters",
            description = "Never calls an AI provider; one screen per provider, empty when none is saved. "
                    + "POST because the filters are many.")
    public List<ScreenerResultResponse> getSaved(@Valid @RequestBody ScreenerRequest request) {
        return screenerService.getSaved(request);
    }

    @PostMapping
    @Operation(summary = "Ask an AI provider for stocks that fit the filters",
            description = "Uses the provider's quota and waits for the answer (up to about two minutes). The result "
                    + "replaces that provider's saved screen for the same filters. provider: AUTO (default; Gemini, "
                    + "then Groq), GEMINI or GROQ. 429 for a limit, 502 for an unusable answer, 503 without an API key.")
    public ScreenerResultResponse screen(@Valid @RequestBody ScreenerRequest request,
            @RequestParam(defaultValue = "AUTO") AiProviderChoice provider) {
        return screenerService.screen(request, provider);
    }
}
