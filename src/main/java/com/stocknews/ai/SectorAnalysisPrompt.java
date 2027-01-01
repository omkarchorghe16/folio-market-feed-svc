package com.stocknews.ai;

import tools.jackson.databind.JsonNode;

import java.util.function.Consumer;

/**
 * What a provider is asked.
 *
 * @param rules       the fixed instructions the answer's format depends on
 * @param ownerPrompt the editable prompt file with its placeholders filled; may be blank
 * @param schema      the JSON schema of the answer
 * @param attachment  a picture or PDF the question is about, only for a provider that reads pictures; null for none
 * @param onDraft     told the answer, as valid JSON, each time more of it is complete; null when nobody waits for that
 */
public record SectorAnalysisPrompt(String rules, String ownerPrompt, String request, JsonNode schema,
        AiAttachment attachment, Consumer<String> onDraft) {

    /**
     * Added to every request whose answer has free sections, so it holds whatever the editable prompt says: the pages
     * draw charts from the numbers in a table. Kept short for Groq's free plan.
     */
    static final String VISUAL_RULE = " The reader prefers visuals and the app draws charts from table numbers: put "
            + "comparable figures in a sections table, one number per cell, one unit per column named in its title.";

    public SectorAnalysisPrompt {
        if (schema != null && schema.path("properties").has("sections") && !rules.endsWith(VISUAL_RULE)) {
            rules = rules + VISUAL_RULE;
        }
    }

    public SectorAnalysisPrompt(String rules, String ownerPrompt, String request, JsonNode schema) {
        this(rules, ownerPrompt, request, schema, null, null);
    }

    public SectorAnalysisPrompt withAttachment(AiAttachment file) {
        return new SectorAnalysisPrompt(rules, ownerPrompt, request, schema, file, onDraft);
    }

    public SectorAnalysisPrompt watchedBy(Consumer<String> listener) {
        return new SectorAnalysisPrompt(rules, ownerPrompt, request, schema, attachment, listener);
    }

    /** The rules followed by the editable prompt. */
    public String instructions() {
        return ownerPrompt.isBlank() ? rules : rules + "\n\n" + ownerPrompt;
    }
}
