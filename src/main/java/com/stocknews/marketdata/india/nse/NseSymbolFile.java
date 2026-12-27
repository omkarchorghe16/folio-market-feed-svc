package com.stocknews.marketdata.india.nse;

/** The CSV lists NSE publishes. */
public enum NseSymbolFile {
    /** EQUITY_L.csv: main board companies. */
    EQUITY,
    /** SME_EQUITY_L.csv: small companies on NSE Emerge. */
    SME,
    /** eq_etfseclist.csv: ETFs. */
    ETF
}
