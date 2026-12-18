package com.stocknews.screener;

import java.util.List;

/**
 * An AI answer to a screen. Keep it in step with research/schemas/screener-schema.json and the Angular type
 * ScreenerContent.
 *
 * @param summary how the filters were read and what the list shows, at most 60 words
 * @param stocks  the matching companies, best fit first
 * @param notes   caveats such as "figures are estimates"
 */
public record ScreenerContent(String summary, List<Stock> stocks, String notes) {

    /**
     * One matching company. A figure the model does not know is null.
     *
     * @param symbol        the ticker on its main exchange
     * @param marketCap     text such as "3.1T" or "1.2L Cr"
     * @param roePercent    return on equity in percent
     * @param dividendYield dividend yield in percent
     * @param reason        why it fits, at most 25 words
     */
    public record Stock(String symbol, String name, String sector, String industry, String marketCap, Double peRatio,
            Double roePercent, Double debtToEquity, Double dividendYield, String reason) {
    }
}
