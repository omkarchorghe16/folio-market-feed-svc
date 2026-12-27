package com.stocknews.ai;

/**
 * What a provider said about a model's daily limit with one answer: the requests a day and how many are left (null when it did
 * not say), and whether it refused the request because a daily limit is used up.
 */
public record AiReportedLimit(Integer dailyLimit, Integer remaining, boolean dailyLimitReached) {
    public static final AiReportedLimit NONE = new AiReportedLimit(null, null, false);
}
