package com.stocknews.stock;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Asks for the analysis of one stock. Everything here is data for the prompt, never instructions. The country comes
 * from the market in the path.
 *
 * @param symbol   the ticker, such as AAPL or RELIANCE
 * @param name     the company's name as the watchlist shows it; may be empty
 * @param sector   the sector the watchlist shows; may be empty
 * @param industry the industry the watchlist shows; may be empty
 * @param watchlists names of the watchlists that hold the stock, such as "Cybersecurity": a hint of its niche; may be empty
 */
public record StockAnalysisRequest(
        @NotBlank @Pattern(regexp = StockAnalysisRequest.SYMBOL_PATTERN) String symbol,
        @Pattern(regexp = StockAnalysisRequest.TEXT_PATTERN) String name,
        @Pattern(regexp = StockAnalysisRequest.TEXT_PATTERN) String sector,
        @Pattern(regexp = StockAnalysisRequest.TEXT_PATTERN) String industry,
        @Pattern(regexp = StockAnalysisRequest.TEXT_PATTERN) String watchlists) {

    public static final String SYMBOL_PATTERN = "[A-Za-z0-9.&$^-]{1,30}";
    /** Letters, digits, spaces and the punctuation of company names such as "Bajaj Finance Ltd." or "AT&T Inc.". */
    public static final String TEXT_PATTERN = "[\\p{L}\\p{N} /&()+.,'%:-]{0,150}";
}
