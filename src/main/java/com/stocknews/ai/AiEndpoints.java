package com.stocknews.ai;

import java.util.regex.Pattern;

/** The calls that start an AI analysis; the rate limit and the provider access check apply to these. */
public final class AiEndpoints {
    /** Every POST that asks a provider for a new analysis, screen or sync of AI text. */
    public static final Pattern AI_POST = Pattern.compile("^/api/(crypto/analysis"
            + "|etf-types/[^/]+/analysis"
            + "|etfs/[^/]+/analysis"
            + "|etfs/[^/]+/splits/analysis"
            + "|ipo/[^/]+/[^/]+/analysis"
            + "|mutual-funds/analysis"
            + "|screener"
            + "|stocks/[^/]+/analysis"
            + "|ai/holdings-files/[^/]+"
            + "|research/sectors/\\d+/analyses"
            + "|research/sectors/\\d+/industries/\\d+/analyses)/?$");

    private AiEndpoints() {
    }
}
