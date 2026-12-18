package com.stocknews.screener;

import com.stocknews.ai.AiProvider;

import java.time.Instant;

/**
 * A saved or fresh screen.
 *
 * @param market      the market that was screened
 * @param provider    who wrote the list
 * @param model       the model that wrote it
 * @param generatedAt when it was written
 * @param content     the list
 */
public record ScreenerResultResponse(ScreenerMarket market, AiProvider provider, String model, Instant generatedAt,
        ScreenerContent content) {
}
