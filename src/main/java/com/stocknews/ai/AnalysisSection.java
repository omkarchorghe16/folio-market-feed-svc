package com.stocknews.ai;

import java.util.List;

/**
 * One part of an AI analysis that the fixed fields cannot hold: whatever the editable prompt asks for, as a title with
 * text, bullets and an optional table. The prompt decides the sections, so a new part needs no code change.
 */
public record AnalysisSection(String title, String text, List<String> bullets, List<String> columns, List<Row> rows) {

    /** One table row; a record of its own because the answer's JSON schema has no array of arrays. */
    public record Row(List<String> cells) {
    }
}
