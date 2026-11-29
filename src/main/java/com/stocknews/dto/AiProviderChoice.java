package com.stocknews.dto;

import com.stocknews.model.AiProvider;

import java.util.List;

/** Which provider to ask: one of them, or AUTO for Gemini and then Groq if Gemini gives nothing. */
public enum AiProviderChoice {
    AUTO(List.of(AiProvider.GEMINI, AiProvider.GROQ)),
    GEMINI(List.of(AiProvider.GEMINI)),
    GROQ(List.of(AiProvider.GROQ));

    private final List<AiProvider> providers;

    AiProviderChoice(List<AiProvider> providers) {
        this.providers = providers;
    }

    /** In the order to try them. */
    public List<AiProvider> providers() {
        return providers;
    }
}
