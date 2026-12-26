package com.stocknews.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.stocknews.common.exception.ResearchRejectedException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

/** The administrator's Claude switch (off until turned on) and model choice, kept in the database. */
@DataJpaTest
@Import({AiProviderSettings.class, ClaudeProperties.class})
class AiProviderSettingsTest {
    @Autowired
    private AiProviderSettings settings;
    @Autowired
    private ClaudeProperties properties;

    @Test
    void theFreeProvidersAreOnUntilSwitchedOff() {
        assertTrue(settings.isEnabled(AiProvider.GEMINI));
        assertTrue(settings.isEnabled(AiProvider.GROQ));

        settings.setEnabled(AiProvider.GROQ, false);

        assertFalse(settings.isEnabled(AiProvider.GROQ));
        assertTrue(settings.isEnabled(AiProvider.GEMINI));
    }

    @Test
    void claudeIsOffAndUsesSonnetUntilAnAdminChangesIt() {
        assertFalse(settings.isClaudeEnabled());
        assertEquals("claude-sonnet-5-5", settings.claudeModel());
    }

    @Test
    void theSwitchAndTheModelAreKept() {
        settings.updateClaude(true, "claude-haiku-5-5");

        assertTrue(settings.isClaudeEnabled());
        assertEquals("claude-haiku-5-5", settings.claudeModel());

        settings.updateClaude(false, "claude-sonnet-5-5");
        assertFalse(settings.isClaudeEnabled());
    }

    @Test
    void aModelThatIsNotOnOfferIsRefusedAndNothingChanges() {
        ResearchRejectedException refused =
                assertThrows(ResearchRejectedException.class, () -> settings.updateClaude(true, "claude-opus-5-5"));

        assertTrue(refused.getMessage().contains("claude-sonnet-5-5"));
        assertFalse(settings.isClaudeEnabled());
    }

    @Test
    void isConfiguredNeedsANonBlankKey() {
        assertFalse(settings.isClaudeConfigured());
        properties.setApiKey("  ");
        assertFalse(settings.isClaudeConfigured());
        properties.setApiKey("a-key");
        assertTrue(settings.isClaudeConfigured());
    }
}
