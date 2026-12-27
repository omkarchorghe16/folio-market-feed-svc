package com.stocknews.marketdata.symbols;

/**
 * One listed security.
 *
 * @param series NSE series or BSE group such as {@code EQ}, {@code SM} or {@code X}; null when the list has none
 * @param isin   null for US securities
 */
public record ListedSymbolRow(String symbol, String name, boolean etf, String exchange, String series, String isin) {
}
