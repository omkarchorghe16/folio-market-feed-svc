package com.stocknews.ai;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** How much of each AI provider's daily limit is used (AdminOnlyFilter lets only an admin through). */
@RestController
@RequestMapping("/api/ai/providers/usage")
@Tag(name = "AI providers", description = "Which providers are switched on, and the admin's switches and Claude model choice.")
public class AiUsageController {
    private final AiUsageService usageService;

    public AiUsageController(AiUsageService usageService) {
        this.usageService = usageService;
    }

    @GetMapping
    @Operation(summary = "Requests sent to each AI provider and its daily limit",
            description = "Admin only. Never calls a provider. models counts the requests since dayStartedAt (midnight Pacific time, "
                    + "when Gemini starts again). dailyLimit and remaining are the provider's own figures and missing until it "
                    + "reports them: Groq does with every answer, Gemini only when it refuses a request over the limit. "
                    + "limitReachedAt is set while the provider refuses requests because a daily limit is used up. "
                    + "appRequests counts the last 24 hours against appLimit, this app's own limit.")
    public AiUsageService.Usage usage() {
        return usageService.today();
    }
}
