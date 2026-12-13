package com.stocknews.mutualfund;

import com.stocknews.mutualfund.MutualFundAnalysisDtos.SubjectKind;

/**
 * What an analysis is about, with the facts the prompt shows.
 *
 * @param key   the category key or the fund's scheme code
 * @param facts lines of figures from the catalog
 */
public record MutualFundSubject(SubjectKind kind, String key, String name, String group, String category, String amc,
        String facts) {
}
