package com.stocknews.holdingsfile;

import com.stocknews.ai.AiProviderException;
import com.stocknews.holdingsfile.HoldingsFileResult.Holding;
import com.stocknews.marketdata.symbols.ListedSymbolRow;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectReader;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/** Checks the AI's answer and finds each holding in our own symbol list, by ISIN, ticker or name. */
@Component
public class HoldingsFileParser {
    private static final int COST_DECIMALS = 6;
    private static final int QUANTITY_DECIMALS = 8;
    private static final int NAME_LENGTH = 160;
    private static final BigDecimal TOO_LARGE = new BigDecimal("1000000000000");
    private static final Pattern EXCHANGE = Pattern.compile("^(?:NSE|BSE|NASDAQ|NYSE|AMEX)\\s*:\\s*|(?:\\.NS|\\.BO|-EQ|-BE)$");
    /** What lists and brokers write differently in the name of one company. */
    private static final Pattern NAME_ENDINGS = Pattern.compile("\\b(?:LTD|LIMITED|INC|INCORPORATED|CORP|CORPORATION|CO|COMPANY|"
            + "PLC|COMMON STOCK|ORDINARY SHARES?|THE)\\b|[^A-Z0-9 ]");

    private final ObjectReader reader;

    public HoldingsFileParser(ObjectMapper objectMapper) {
        this.reader = objectMapper.reader().without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    record Answer(List<Row> holdings, String notes) {
    }

    record Row(String symbol, String name, String isin, String assetType, BigDecimal quantity, BigDecimal averageCost,
            BigDecimal invested) {
    }

    /** What the answer says, checked. */
    record Parsed(List<Holding> holdings, String notes) {
    }

    /** @throws AiProviderException when the text is not a usable list; an empty list is usable */
    Parsed parse(String json, List<ListedSymbolRow> listed) {
        Answer answer = read(json);
        SymbolIndex index = new SymbolIndex(listed);
        Map<String, Holding> holdings = new LinkedHashMap<>();
        if (answer.holdings() != null) {
            answer.holdings().stream().filter(Objects::nonNull)
                    .filter(row -> !isBlank(row.symbol()) || !isBlank(row.name()))
                    // Sold, but still on the statement.
                    .filter(row -> row.quantity() == null || row.quantity().signum() != 0)
                    .map(row -> toHolding(row, index))
                    .forEach(holding -> holdings.merge(
                            holding.symbol().isEmpty() ? "name:" + holding.name() : holding.symbol(), holding, HoldingsFileParser::together));
        }
        return new Parsed(List.copyOf(holdings.values()), answer.notes() == null ? "" : answer.notes().strip());
    }

    private Answer read(String json) {
        try {
            Answer answer = reader.forType(Answer.class).readValue(json);
            if (answer == null) {
                throw new AiProviderException("The AI answer was not a list of holdings");
            }
            return answer;
        } catch (JacksonException exception) {
            // The cause is dropped: Jackson messages quote the answer.
            throw new AiProviderException("The AI answer was not a list of holdings");
        }
    }

    private static Holding toHolding(Row row, SymbolIndex index) {
        String symbol = isBlank(row.symbol()) ? "" : EXCHANGE.matcher(row.symbol().strip().toUpperCase(Locale.ROOT)).replaceAll("");
        ListedSymbolRow match = index.find(row.isin(), symbol, row.name());
        BigDecimal quantity = usable(row.quantity(), QUANTITY_DECIMALS);
        if (quantity != null && quantity.signum() == 0) {
            quantity = null;
        }
        BigDecimal cost = usable(row.averageCost(), COST_DECIMALS);
        BigDecimal invested = usable(row.invested(), COST_DECIMALS);
        if (cost == null && invested != null && quantity != null) {
            cost = invested.divide(quantity, COST_DECIMALS, RoundingMode.HALF_UP).stripTrailingZeros();
        }
        String name = match != null && !isBlank(match.name()) ? match.name() : isBlank(row.name()) ? symbol : row.name().strip();
        String assetType = match != null ? (match.etf() ? "ETF" : "STOCK") : "ETF".equals(row.assetType()) ? "ETF" : "STOCK";
        return new Holding(match != null ? match.symbol() : symbol, name.substring(0, Math.min(name.length(), NAME_LENGTH)), assetType,
                quantity, cost, match != null);
    }

    /** Null for a number that cannot be a holding's: a short position, or a misread one. */
    private static BigDecimal usable(BigDecimal value, int decimals) {
        if (value == null || value.signum() < 0 || value.compareTo(TOO_LARGE) >= 0) {
            return null;
        }
        BigDecimal rounded = value.setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros();
        return rounded.scale() < 0 ? rounded.setScale(0) : rounded;
    }

    /** One company twice, as in two accounts: all shares, at their average cost. What one of the two lacks stays open. */
    private static Holding together(Holding one, Holding other) {
        BigDecimal quantity = one.quantity() == null || other.quantity() == null ? null : one.quantity().add(other.quantity());
        BigDecimal cost = quantity == null || one.averageCost() == null || other.averageCost() == null ? null
                : one.quantity().multiply(one.averageCost()).add(other.quantity().multiply(other.averageCost()))
                        .divide(quantity, COST_DECIMALS, RoundingMode.HALF_UP).stripTrailingZeros();
        return new Holding(one.symbol(), one.name(), one.assetType(), quantity, cost == null || cost.scale() >= 0 ? cost : cost.setScale(0),
                one.listed());
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    /** The symbol list of one country, to look up in three ways. */
    private static final class SymbolIndex {
        private final Map<String, ListedSymbolRow> byIsin = new HashMap<>();
        private final Map<String, ListedSymbolRow> bySymbol = new HashMap<>();
        private final Map<String, ListedSymbolRow> byName = new HashMap<>();

        SymbolIndex(List<ListedSymbolRow> listed) {
            for (ListedSymbolRow row : listed) {
                bySymbol.putIfAbsent(row.symbol(), row);
                if (row.isin() != null) {
                    byIsin.putIfAbsent(row.isin(), row);
                }
                if (!isBlank(row.name())) {
                    byName.putIfAbsent(plain(row.name()), row);
                }
            }
        }

        /**
         * The ISIN is certain. In India a broker's own short code can be another company's ticker, so there a full name that
         * is in the list wins over the code.
         */
        ListedSymbolRow find(String isin, String symbol, String name) {
            ListedSymbolRow byNumber = isin == null ? null : byIsin.get(isin.strip().toUpperCase(Locale.ROOT));
            if (byNumber != null) {
                return byNumber;
            }
            ListedSymbolRow named = isBlank(name) ? null : byName.get(plain(name));
            ListedSymbolRow coded = bySymbol.get(symbol);
            boolean nameWins = named != null && (coded == null || named.isin() != null);
            return nameWins ? named : coded;
        }

        private static String plain(String name) {
            return NAME_ENDINGS.matcher(name.toUpperCase(Locale.ROOT)).replaceAll(" ").replaceAll("\\s+", " ").strip();
        }
    }
}
