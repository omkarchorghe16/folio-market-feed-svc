package com.stocknews.ai;

import com.stocknews.common.exception.ResearchRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What an administrator controls about Claude: whether it is switched on (off until then, because every request costs money)
 * and which model it asks. Kept in the database so the choice survives a restart and needs no deploy. The key itself is not
 * here: it is an environment variable (claude.api-key).
 */
@Service
public class AiProviderSettings {
    static final String CLAUDE_ENABLED = "claude.enabled";
    static final String CLAUDE_MODEL = "claude.model";

    private final AiSettingRepository repository;
    private final ClaudeProperties claudeProperties;

    public AiProviderSettings(AiSettingRepository repository, ClaudeProperties claudeProperties) {
        this.repository = repository;
        this.claudeProperties = claudeProperties;
    }

    /** The administrator's switch; false until it is turned on. */
    @Transactional(readOnly = true)
    public boolean isClaudeEnabled() {
        return repository.findById(CLAUDE_ENABLED).map(setting -> "true".equals(setting.getValue())).orElse(false);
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
        repository.save(new AiSetting(CLAUDE_ENABLED, Boolean.toString(enabled)));
        repository.save(new AiSetting(CLAUDE_MODEL, model));
    }
}
