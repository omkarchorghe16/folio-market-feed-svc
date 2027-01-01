package com.stocknews.ai;

import java.util.List;

/** One AI provider that can write a sector analysis. */
public interface SectorAnalysisClient {

    AiProvider provider();

    /** True when an API key is set. */
    boolean isConfigured();

    /** The parts this provider writes, CORE first. */
    List<SectorAnalysisPart> parts();

    /** Whether the provider's quota has room for long extra content, such as a table of stocks. */
    default boolean hasRoomForExtraSections() {
        return parts().size() > 1;
    }

    /** Whether the provider's model can read a picture or PDF that comes with the question. */
    default boolean readsPictures() {
        return false;
    }

    /**
     * @return the part, which the caller checks
     * @throws AiProviderException when the provider gives no complete answer
     */
    SectorAnalysisAnswer fetchAnalysis(SectorAnalysisPrompt prompt);
}
