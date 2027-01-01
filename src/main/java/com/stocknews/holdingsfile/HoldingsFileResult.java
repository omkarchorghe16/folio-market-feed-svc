package com.stocknews.holdingsfile;

import com.stocknews.ai.AiProvider;

import java.math.BigDecimal;
import java.util.List;

/**
 * The holdings found in a file, for the person to check. Nothing of it is saved.
 *
 * @param picture   whether the file went to the AI as it is, because it is a picture or a scan
 * @param shortened whether the file was too long to be read whole
 * @param notes     what the AI left out or was not sure of
 */
public record HoldingsFileResult(HoldingsFileType fileType, AiProvider provider, String model, boolean picture,
        boolean shortened, List<Holding> holdings, String notes) {

    /**
     * @param symbol      empty when the file shows none and the name is not in our symbol list
     * @param averageCost per share; null when the file does not show what was paid
     * @param listed      whether our symbol list of the country has it; if not, the symbol needs a look
     */
    public record Holding(String symbol, String name, String assetType, BigDecimal quantity, BigDecimal averageCost,
            boolean listed) {
    }
}
