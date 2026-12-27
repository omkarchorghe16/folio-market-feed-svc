package com.stocknews.marketdata.india.nse;

/**
 * One India-listed security from the stored symbol lists.
 *
 * @param symbol trading symbol, for example {@code RELIANCE} or {@code NIFTYBEES}
 * @param name   company name (equities) or security name (ETFs)
 * @param type   {@link NseSymbolType#EQUITY} or {@link NseSymbolType#ETF}
 * @param series NSE series such as {@code EQ} or {@code BE}, or the BSE group (null for ETFs)
 * @param isin   ISIN, for example {@code INE002A01018}
 * @param exchange {@code NSE}, or {@code BSE} for a company that is not on NSE
 */
public record NseSymbol(String symbol, String name, NseSymbolType type, String series, String isin, String exchange) {
}
