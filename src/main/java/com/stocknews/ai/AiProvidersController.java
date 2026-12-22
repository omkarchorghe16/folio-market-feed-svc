package com.stocknews.ai;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Which AI providers the caller may use besides the free ones, and the administrator's control of Claude. Claude is paid per
 * request and for administrators only (AiProviderAccessFilter enforces that on the calls that start an analysis).
 */
@RestController
@RequestMapping("/api/ai/providers")
@Tag(name = "AI providers", description = "Whether Claude, the paid provider, is available, and the admin's switch and model choice.")
public class AiProvidersController {
    private final AiProviderSettings settings;
    private final ClaudeProperties properties;

    public AiProvidersController(AiProviderSettings settings, ClaudeProperties properties) {
        this.settings = settings;
        this.properties = properties;
    }

    /** What the caller may use. */
    public record Availability(Claude claude) {
        /** available: an administrator, Claude switched on and a key set. model is shown to an administrator only. */
        public record Claude(boolean available, boolean paid, String model) {
        }
    }

    /** What an administrator controls. */
    public record ClaudeSettings(boolean enabled, boolean configured, boolean paid, String model, List<ClaudeProperties.ModelOption> models) {
    }

    public record ClaudeUpdate(boolean enabled, @NotBlank String model) {
    }

    @GetMapping
    @Operation(summary = "Which paid AI provider the caller may use",
            description = "claude.available is true for an administrator while Claude is switched on and has a key; false for everyone "
                    + "else, whatever the switch says. Needs a token.")
    public Availability availability(HttpServletRequest request) {
        boolean admin = Boolean.TRUE.equals(request.getAttribute(AiProviderAccessFilter.ADMIN));
        boolean available = admin && settings.isClaudeEnabled() && settings.isClaudeConfigured();
        return new Availability(new Availability.Claude(available, true, available ? settings.claudeModel() : null));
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

    private ClaudeSettings current() {
        return new ClaudeSettings(settings.isClaudeEnabled(), settings.isClaudeConfigured(), true, settings.claudeModel(),
                properties.getModels());
    }
}
