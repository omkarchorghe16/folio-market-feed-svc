package com.stocknews.ai;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.function.Consumer;

/**
 * What a provider is asked.
 *
 * @param rules       the fixed instructions the answer's format depends on
 * @param ownerPrompt the editable prompt file with its placeholders filled; may be blank
 * @param schema      the JSON schema of the answer
 * @param onDraft     told the answer, as valid JSON, each time more of it is complete; null when nobody waits for that
 */
public record SectorAnalysisPrompt(String rules, String ownerPrompt, String request, JsonNode schema,
        Consumer<String> onDraft) {

    public SectorAnalysisPrompt(String rules, String ownerPrompt, String request, JsonNode schema) {
        this(rules, ownerPrompt, request, schema, null);
    }

    public SectorAnalysisPrompt watchedBy(Consumer<String> listener) {
        return new SectorAnalysisPrompt(rules, ownerPrompt, request, schema, listener);
    }

    /** The rules followed by the editable prompt. */
    public String instructions() {
        return ownerPrompt.isBlank() ? rules : rules + "\n\n" + ownerPrompt;
    }
}
