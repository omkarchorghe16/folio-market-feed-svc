package com.stocknews.marketdata.us.market;

import com.stocknews.marketdata.symbols.ListedSymbolRow;
import com.stocknews.marketdata.us.alphavantage.AlphaVantageOverview;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketData;
import com.stocknews.marketdata.us.fmp.FmpStockProfile;
import com.stocknews.marketdata.us.twelvedata.TwelveDataQuote;

/** What is saved for one US symbol, by provider; a provider without a row is null. */
public record UsSavedMarketData(FinnhubMarketData finnhub, FmpStockProfile fmp, TwelveDataQuote twelveData,
                                AlphaVantageOverview alphaVantage, ListedSymbolRow listed) {

    /** False when only the symbol list knows it. */
    boolean hasMarketData() {
        return finnhub != null || fmp != null || twelveData != null || alphaVantage != null;
    }
}
