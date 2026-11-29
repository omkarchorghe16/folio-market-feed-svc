package com.stocknews.ai;

import com.stocknews.model.AiProvider;

/** One AI provider that can write a sector analysis. */
public interface SectorAnalysisClient {

    AiProvider provider();

    /** True when an API key is set. */
    boolean isConfigured();

    /**
     * @return the analysis, which the caller checks
     * @throws AiProviderException when the provider gives no complete answer
     */
    SectorAnalysisAnswer fetchAnalysis(SectorAnalysisPrompt prompt);
}
