package com.stocknews.ai;

import com.stocknews.model.AiProvider;

/** One AI provider that can write a sector analysis. */
public interface SectorAnalysisClient {

    AiProvider provider();

    /** True when an API key is set. */
    boolean isConfigured();

    String model();

    /**
     * @return the analysis as JSON text that should match the prompt's schema; the caller checks it
     * @throws AiProviderException when the provider gives no complete answer
     */
    String fetchAnalysis(SectorAnalysisPrompt prompt);
}
