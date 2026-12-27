package com.stocknews.ai;

/** A model's requests a day and how many are left, as its provider reported them with one answer; null when it did not. */
public record AiReportedLimit(Integer dailyLimit, Integer remaining) {
    public static final AiReportedLimit NONE = new AiReportedLimit(null, null);
}
