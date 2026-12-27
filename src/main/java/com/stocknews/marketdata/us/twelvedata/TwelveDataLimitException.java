package com.stocknews.marketdata.us.twelvedata;

/** Twelve Data refused a call because the free plan's credits are used up, for this minute or for the day. */
public class TwelveDataLimitException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final boolean daily;

    public TwelveDataLimitException(boolean daily) {
        super("Twelve Data " + (daily ? "daily" : "minute") + " limit reached");
        this.daily = daily;
    }

    public boolean isDaily() {
        return daily;
    }
}
