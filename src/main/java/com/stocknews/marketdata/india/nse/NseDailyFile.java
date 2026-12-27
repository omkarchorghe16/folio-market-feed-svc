package com.stocknews.marketdata.india.nse;

/** The files NSE publishes after each trading day that the app reads. */
public enum NseDailyFile {
    /** Prices and volume of everything that traded. */
    PRICES,
    /** P/E of each company. */
    PE,
    /** 52-week high and low of stocks and ETFs. */
    WEEK_52,
    /** Market cap of each company (inside NSE's daily zip file). */
    MARKET_CAP
}
