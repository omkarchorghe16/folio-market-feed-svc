package com.stocknews.ai;

import java.util.List;
import java.util.Objects;

/** Checks the open sections and the news of an analysis before they are saved; unusable entries are left out. */
public final class AnalysisSections {
    static final int MAX_SECTIONS = 40;
    static final int MAX_BULLETS = 30;
    static final int MAX_COLUMNS = 10;
    static final int MAX_ROWS = 60;
    static final int MAX_NEWS = 15;

    private AnalysisSections() {
    }

    public static List<AnalysisSection> clean(List<AnalysisSection> raw) {
        if (raw == null) {
            return List.of();
        }
        return raw.stream()
                .filter(Objects::nonNull)
                .filter(section -> !isBlank(section.title()))
                .map(AnalysisSections::cleanSection)
                .filter(section -> !isBlank(section.text()) || !section.bullets().isEmpty() || !section.rows().isEmpty())
                .limit(MAX_SECTIONS)
                .toList();
    }

    /** Keeps only articles with a headline and an https link. */
    public static List<AnalysisNewsItem> cleanNews(List<AnalysisNewsItem> raw) {
        if (raw == null) {
            return List.of();
        }
        return raw.stream()
                .filter(Objects::nonNull)
                .filter(item -> !isBlank(item.headline()) && item.url() != null && item.url().startsWith("https://"))
                .limit(MAX_NEWS)
                .toList();
    }

    private static AnalysisSection cleanSection(AnalysisSection section) {
        List<String> columns = texts(section.columns()).stream().limit(MAX_COLUMNS).toList();
        List<AnalysisSection.Row> rows = section.rows() == null ? List.<AnalysisSection.Row>of()
                : section.rows().stream()
                        .filter(Objects::nonNull)
                        .map(row -> new AnalysisSection.Row(row.cells() == null ? List.<String>of()
                                : row.cells().stream().map(cell -> cell == null ? "" : cell.strip())
                                        .limit(MAX_COLUMNS).toList()))
                        .filter(row -> row.cells().stream().anyMatch(cell -> !cell.isEmpty()))
                        .limit(MAX_ROWS)
                        .toList();
        return new AnalysisSection(section.title().strip(), section.text() == null ? "" : section.text().strip(),
                texts(section.bullets()).stream().limit(MAX_BULLETS).toList(), columns, rows);
    }

    private static List<String> texts(List<String> texts) {
        return texts == null ? List.of()
                : texts.stream().filter(text -> !isBlank(text)).map(String::strip).toList();
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
