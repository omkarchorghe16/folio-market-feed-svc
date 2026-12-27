package com.stocknews.marketdata.us.nasdaq;

/** The two Nasdaq Trader symbol-directory files that together cover every US-listed security. */
public enum NasdaqSymbolFile {
    /** nasdaqlisted.txt: securities listed on NASDAQ. */
    NASDAQ_LISTED,
    /** otherlisted.txt: securities listed on NYSE, NYSE American, NYSE Arca, Cboe and IEX. */
    OTHER_LISTED
}
