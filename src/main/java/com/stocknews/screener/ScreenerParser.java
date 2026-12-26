package com.stocknews.screener;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.stocknews.ai.AiProviderException;
import com.stocknews.screener.ScreenerContent.Stock;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Checks an AI answer to a screen before it is saved: only empty rows and repeats of a company are dropped. */
@Component
public class ScreenerParser {
    private final ObjectReader reader;

    public ScreenerParser(ObjectMapper objectMapper) {
        this.reader = objectMapper.reader().without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /**
     * @throws AiProviderException when the text is not a usable list
     */
    public ScreenerContent parse(String json) {
        ScreenerContent raw = read(json);
        Map<String, Stock> bySymbol = new LinkedHashMap<>();
        if (raw.stocks() != null) {
            raw.stocks().stream()
                    .filter(Objects::nonNull)
                    .filter(stock -> !isBlank(stock.symbol()) || !isBlank(stock.name()))
                    .forEach(stock -> bySymbol.putIfAbsent(key(stock), stock));
        }
        List<Stock> stocks = bySymbol.entrySet().stream()
                .map(entry -> withSymbol(entry.getValue(), symbol(entry.getValue())))
                .toList();
        if (stocks.isEmpty() && isBlank(raw.summary())) {
            throw new AiProviderException("The AI answer had no stocks and no explanation");
        }
        return new ScreenerContent(raw.summary(), stocks, raw.notes());
    }

    private ScreenerContent read(String json) {
        try {
            ScreenerContent raw = reader.forType(ScreenerContent.class).readValue(json);
            if (raw == null) {
                throw new AiProviderException("The AI answer was not valid screen data");
            }
            return raw;
        } catch (JsonProcessingException exception) {
            // The cause is dropped: Jackson messages quote the answer.
            throw new AiProviderException("The AI answer was not valid screen data");
        }
    }

    /** A repeat has the same ticker, or the same name where there is no ticker. */
    private static String key(Stock stock) {
        return isBlank(stock.symbol()) ? "name:" + stock.name().trim().toUpperCase(Locale.ROOT) : symbol(stock);
    }

    private static String symbol(Stock stock) {
        return isBlank(stock.symbol()) ? "" : stock.symbol().trim().toUpperCase(Locale.ROOT);
    }

    private static Stock withSymbol(Stock stock, String symbol) {
        return new Stock(symbol, stock.name(), stock.sector(), stock.industry(), stock.marketCap(), stock.peRatio(),
                stock.roePercent(), stock.debtToEquity(), stock.dividendYield(), stock.reason());
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
