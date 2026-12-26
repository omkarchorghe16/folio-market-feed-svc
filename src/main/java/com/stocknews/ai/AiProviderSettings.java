package com.stocknews.ai;

import com.stocknews.common.exception.ResearchRejectedException;
import org.springframework.http.HttpStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/**
 * What an administrator controls about the AI providers: which are switched on (Gemini and Groq until switched off; Claude
 * off until switched on, because every request costs money) and which model Claude asks. Kept in the database so the choice
 * survives a restart and needs no deploy. The keys are not here: they are environment variables.
 */
@Service
@Slf4j
public class AiProviderSettings {
    static final String CLAUDE_MODEL = "claude.model";

    private final AiSettingRepository repository;
    private final ClaudeProperties claudeProperties;

    public AiProviderSettings(AiSettingRepository repository, ClaudeProperties claudeProperties) {
        this.repository = repository;
        this.claudeProperties = claudeProperties;
    }

    /** The administrator's switch for a provider. Until it is changed the free providers are on and a paid one is off. */
    @Transactional(readOnly = true)
    public boolean isEnabled(AiProvider provider) {
        return repository.findById(enabledKey(provider)).map(setting -> "true".equals(setting.getValue()))
                .orElse(!provider.isPaid());
    }

    /** Saves the switch of one provider; it applies to the next request. */
    @Transactional
    public void setEnabled(AiProvider provider, boolean enabled) {
        repository.save(new AiSetting(enabledKey(provider), Boolean.toString(enabled)));
        log.info("AI provider switched: provider={} enabled={}", provider, enabled);
    }

    /** Claude's switch; false until it is turned on. */
    @Transactional(readOnly = true)
    public boolean isClaudeEnabled() {
        return isEnabled(AiProvider.CLAUDE);
    }

    private static String enabledKey(AiProvider provider) {
        return provider.name().toLowerCase(Locale.ROOT) + ".enabled";
    }

    /** True when an API key is set (claude.api-key). */
    public boolean isClaudeConfigured() {
        String key = claudeProperties.getApiKey();
        return key != null && !key.isBlank();
    }

    /** The chosen model, else the configured default; always one of the models on offer. */
    @Transactional(readOnly = true)
    public String claudeModel() {
        return repository.findById(CLAUDE_MODEL).map(AiSetting::getValue).filter(claudeProperties::isKnownModel)
                .orElse(claudeProperties.getModel());
    }

    /** Saves the switch and the model; refuses a model that is not on offer. */
    @Transactional
    public void updateClaude(boolean enabled, String model) {
        if (!claudeProperties.isKnownModel(model)) {
            throw new ResearchRejectedException(HttpStatus.BAD_REQUEST,
                    "Unknown Claude model. Choose one of: " + String.join(", ",
                            claudeProperties.getModels().stream().map(ClaudeProperties.ModelOption::id).toList()) + ".");
        }
        setEnabled(AiProvider.CLAUDE, enabled);
        repository.save(new AiSetting(CLAUDE_MODEL, model));
    }
}
