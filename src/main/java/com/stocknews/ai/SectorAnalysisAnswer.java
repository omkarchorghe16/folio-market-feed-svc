package com.stocknews.ai;

/**
 * A provider's answer.
 *
 * @param model the model that wrote it
 * @param json  JSON text that should match the prompt's schema
 */
public record SectorAnalysisAnswer(String model, String json) {
}
