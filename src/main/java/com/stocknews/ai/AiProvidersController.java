package com.stocknews.ai;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

/**
 * Which AI providers the caller may use, and the administrator's switches and Claude model choice. Claude is paid per
 * request and for administrators only (AiProviderAccessFilter enforces that on the calls that start an analysis).
 */
@RestController
@RequestMapping("/api/ai/providers")
@Tag(name = "AI providers", description = "Which providers are switched on, and the admin's switches and Claude model choice.")
public class AiProvidersController {
    private final AiProviderSettings settings;
    private final ClaudeProperties properties;
    private final GeminiProperties gemini;
    private final GroqProperties groq;

    public AiProvidersController(AiProviderSettings settings, ClaudeProperties properties, GeminiProperties gemini,
            GroqProperties groq) {
        this.settings = settings;
        this.properties = properties;
        this.gemini = gemini;
        this.groq = groq;
    }

    /** What the caller may use. providers: the ones switched on that this caller may ask, Gemini and Groq first. */
    public record Availability(List<AiProvider> providers, Claude claude) {
        /** available: an administrator, Claude switched on and a key set. model is shown to an administrator only. */
        public record Claude(boolean available, boolean paid, String model) {
        }
    }

    /** What an administrator controls. */
    public record ClaudeSettings(boolean enabled, boolean configured, boolean paid, String model, List<ClaudeProperties.ModelOption> models) {
    }

    public record ClaudeUpdate(boolean enabled, @NotBlank String model) {
    }

    /** One provider's switch. configured says an API key is set; the key itself is never returned. */
    public record Switch(AiProvider provider, String name, boolean paid, boolean enabled, boolean configured) {
    }

    public record SwitchUpdate(@NotNull Boolean enabled) {
    }

    @GetMapping
    @Operation(summary = "Which AI providers the caller may use",
            description = "providers lists the ones switched on; Claude only for an administrator. claude.available is true for an administrator while Claude is switched on and has a key; false for everyone "
                    + "else, whatever the switch says. Needs a token.")
    public Availability availability(HttpServletRequest request) {
        boolean admin = Boolean.TRUE.equals(request.getAttribute(AiProviderAccessFilter.ADMIN));
        boolean available = admin && settings.isClaudeEnabled() && settings.isClaudeConfigured();
        List<AiProvider> offered = Arrays.stream(AiProvider.values())
                .filter(provider -> provider.isPaid() ? available : settings.isEnabled(provider))
                .toList();
        return new Availability(offered, new Availability.Claude(available, true, available ? settings.claudeModel() : null));
    }

    @GetMapping("/switches")
    @Operation(summary = "Every provider's on and off switch", description = "Admin only.")
    public List<Switch> switches() {
        return Arrays.stream(AiProvider.values())
                .map(provider -> new Switch(provider, provider.displayName(), provider.isPaid(),
                        settings.isEnabled(provider), hasKey(provider)))
                .toList();
    }

    @PutMapping("/switches/{provider}")
    @Operation(summary = "Switch one provider on or off",
            description = "Admin only. A provider that is off is skipped by every new analysis; saved analyses are kept.")
    public List<Switch> update(@PathVariable AiProvider provider, @Valid @RequestBody SwitchUpdate update) {
        settings.setEnabled(provider, update.enabled());
        return switches();
    }

    @GetMapping("/claude")
    @Operation(summary = "Claude's switch, key state and model choice",
            description = "Admin only. configured says an API key is set; the key itself is never returned.")
    public ClaudeSettings claude() {
        return current();
    }

    @PutMapping("/claude")
    @Operation(summary = "Switch Claude on or off and choose its model",
            description = "Admin only. Claude is off until switched on. model must be one of the models in the answer of GET.")
    public ClaudeSettings update(@Valid @RequestBody ClaudeUpdate update) {
        settings.updateClaude(update.enabled(), update.model());
        return current();
    }

    private boolean hasKey(AiProvider provider) {
        String key = switch (provider) {
            case GEMINI -> gemini.getApiKey();
            case GROQ -> groq.getApiKey();
            case CLAUDE -> properties.getApiKey();
        };
        return key != null && !key.isBlank();
    }

    private ClaudeSettings current() {
        return new ClaudeSettings(settings.isClaudeEnabled(), settings.isClaudeConfigured(), true, settings.claudeModel(),
                properties.getModels());
    }
}
