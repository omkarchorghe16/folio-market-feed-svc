package com.stocknews.ai;

/**
 * One news item found for an analysis. It has no link on purpose: the app shows the headline, the publisher and the
 * date. date is yyyy-MM-dd, or empty when the source gave none.
 */
public record AnalysisNewsItem(String date, String headline, String publisher) {
}
