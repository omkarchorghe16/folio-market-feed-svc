package com.stocknews.ai;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * What a provider is asked.
 *
 * @param rules       the fixed instructions the answer's format depends on
 * @param ownerPrompt the editable prompt file with its placeholders filled; may be blank
 * @param schema      the JSON schema of the answer
 */
public record SectorAnalysisPrompt(String rules, String ownerPrompt, String request, JsonNode schema) {

    /** The rules followed by the editable prompt. */
    public String instructions() {
        return ownerPrompt.isBlank() ? rules : rules + "\n\n" + ownerPrompt;
    }
}
