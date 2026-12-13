package com.stocknews.research;

/**
 * Whether a company and ticker written by an AI agree with the market's official symbol list.
 *
 * @param name       the company as the analysis writes it
 * @param symbol     the ticker as the analysis writes it
 * @param listedName the list's name for the ticker; null when it is not listed
 */
public record TickerCheck(String name, String symbol, Status status, String listedName) {

    /** MATCH: the names agree. OTHER_COMPANY: the ticker is listed under another name. NOT_LISTED: no such ticker. */
    public enum Status {
        MATCH,
        OTHER_COMPANY,
        NOT_LISTED
    }
}
