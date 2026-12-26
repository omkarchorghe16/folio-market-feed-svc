package com.stocknews.ai;

import java.util.List;

/**
 * Which provider to ask: one of them, or AUTO for Gemini and then Groq if Gemini gives nothing. AUTO never asks Claude,
 * which is paid: it is asked only when someone chooses it by name. A provider that is switched off is skipped.
 */
public enum AiProviderChoice {
    AUTO(List.of(AiProvider.GEMINI, AiProvider.GROQ)),
    GEMINI(List.of(AiProvider.GEMINI)),
    GROQ(List.of(AiProvider.GROQ)),
    CLAUDE(List.of(AiProvider.CLAUDE));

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
