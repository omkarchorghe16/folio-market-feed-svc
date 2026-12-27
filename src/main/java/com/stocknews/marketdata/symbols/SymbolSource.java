package com.stocknews.marketdata.symbols;

import java.util.Arrays;
import java.util.List;

/**
 * One downloaded list of symbols. A market's lists are merged in the order they stand here: when two of them have the same
 * security, the first one wins.
 */
public enum SymbolSource {
    /** NSE's list of ETFs. */
    NSE_ETF(SymbolMarket.INDIA),
    /** NSE's main board companies. */
    NSE_EQUITY(SymbolMarket.INDIA),
    /** Small companies on NSE Emerge, which NSE leaves out of its main list. */
    NSE_SME(SymbolMarket.INDIA),
    /** What trades on NSE and is in none of its lists, such as REITs and infrastructure trusts (from Upstox). */
    NSE_OTHER(SymbolMarket.INDIA),
    /** Every company on BSE (from Upstox); after the merge, those that are not on NSE. */
    BSE_EQUITY(SymbolMarket.INDIA),
    /** Nasdaq Trader's nasdaqlisted.txt. */
    NASDAQ_LISTED(SymbolMarket.US),
    /** Nasdaq Trader's otherlisted.txt: NYSE, NYSE American, NYSE Arca, Cboe and IEX. */
    OTHER_LISTED(SymbolMarket.US);

    private final SymbolMarket market;

    SymbolSource(SymbolMarket market) {
        this.market = market;
    }

    public static List<SymbolSource> of(SymbolMarket market) {
        return Arrays.stream(values()).filter(source -> source.market == market).toList();
    }
}
