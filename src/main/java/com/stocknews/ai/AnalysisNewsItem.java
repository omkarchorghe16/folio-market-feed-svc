package com.stocknews.ai;

/**
 * One news article found for an analysis. The link comes from the news source, never from the AI, so it opens the
 * article it names. date is yyyy-MM-dd, or empty when the source gave none.
 */
public record AnalysisNewsItem(String date, String headline, String publisher, String url) {
}
