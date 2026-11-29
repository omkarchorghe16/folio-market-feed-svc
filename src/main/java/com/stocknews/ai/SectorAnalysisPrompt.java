package com.stocknews.ai;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * What a provider is asked.
 *
 * @param schema the JSON schema of the answer
 */
public record SectorAnalysisPrompt(String instructions, String request, JsonNode schema) {
}
