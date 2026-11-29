package com.stocknews.ai;

import com.stocknews.model.AiProvider;

import java.util.List;

/** One AI provider that can write a sector analysis. */
public interface SectorAnalysisClient {

    AiProvider provider();

    /** True when an API key is set. */
    boolean isConfigured();

    /** The parts this provider writes, CORE first. */
    List<SectorAnalysisPart> parts();

    /**
     * @return the part, which the caller checks
     * @throws AiProviderException when the provider gives no complete answer
     */
    SectorAnalysisAnswer fetchAnalysis(SectorAnalysisPrompt prompt);
}
