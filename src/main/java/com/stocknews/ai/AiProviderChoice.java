package com.stocknews.ai;

import java.util.List;

/**
 * Which provider to ask: one of them, or AUTO for Gemini and then Groq if Gemini gives nothing. CLAUDE_FIRST is what AUTO
 * becomes for an administrator while Claude is switched on (AiProviderAccessFilter); nobody asks for it by name.
 */
public enum AiProviderChoice {
    AUTO(List.of(AiProvider.GEMINI, AiProvider.GROQ)),
    GEMINI(List.of(AiProvider.GEMINI)),
    GROQ(List.of(AiProvider.GROQ)),
    CLAUDE(List.of(AiProvider.CLAUDE)),
    CLAUDE_FIRST(List.of(AiProvider.CLAUDE, AiProvider.GEMINI, AiProvider.GROQ));

    private final List<AiProvider> providers;

    AiProviderChoice(List<AiProvider> providers) {
        this.providers = providers;
    }

    /** In the order to try them. */
    public List<AiProvider> providers() {
        return providers;
    }

    /** True when the choice may ask Claude, which only an administrator may do. */
    public boolean includesClaude() {
        return providers.contains(AiProvider.CLAUDE);
    }
}
