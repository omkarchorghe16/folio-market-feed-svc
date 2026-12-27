package com.stocknews.marketdata.india.nse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Reads NSE's daily CSV files. Columns are found by header name, and lines above the header are skipped. A symbol can
 * trade in several series; the main one is taken, and bonds and other series are left out.
 */
final class NseDailyFileParser {
    /** Company and ETF shares, the most usual first: main board, trade-to-trade, small companies, trusts. */
    private static final List<String> SHARE_SERIES = List.of("EQ", "BE", "BZ", "SM", "ST", "SZ", "RR", "IV");
    private static final DateTimeFormatter TRADE_DATE = new DateTimeFormatterBuilder().parseCaseInsensitive()
            .appendPattern("dd-MMM-yyyy").toFormatter(Locale.ENGLISH);

    private NseDailyFileParser() {
    }

    /** One line, by the header's name in capitals without spaces and punctuation. */
    record Row(Map<String, Integer> columns, List<String> cells) {
        Optional<String> text(String column) {
            Integer index = columns.get(column);
            if (index == null || index >= cells.size()) {
                return Optional.empty();
            }
            return Optional.of(cells.get(index).trim()).filter(value -> !value.isEmpty());
        }

        /** Null for a missing value, for text such as "-", and for zero, which NSE writes for "none". */
        BigDecimal positive(String column) {
            return text(column).map(value -> {
                try {
                    return new BigDecimal(value.replace(",", ""));
                } catch (NumberFormatException exception) {
                    return null;
                }
            }).filter(value -> value.signum() > 0).orElse(null);
        }

        /** Null when the date is missing or not readable. */
        LocalDate date(String column) {
            return text(column).map(value -> {
                try {
                    return LocalDate.parse(value, TRADE_DATE);
                } catch (DateTimeParseException exception) {
                    return null;
                }
            }).orElse(null);
        }
    }

    /**
     * The share rows by symbol.
     *
     * @throws IllegalArgumentException when a needed column is missing, or there are no rows
     */
    static Map<String, Row> parse(String csv, NseDailyFile file, String... neededColumns) {
        List<List<String>> lines = csv.lines().map(NseSymbolCsvParser::splitLine).toList();
        Map<String, Integer> columns = null;
        Map<String, Row> rows = new HashMap<>();
        for (List<String> cells : lines) {
            if (columns == null) {
                Map<String, Integer> header = NseSymbolCsvParser.headerIndex(cells);
                if (header.containsKey("SYMBOL")) {
                    columns = header;
                }
                continue;
            }
            Row row = new Row(columns, cells);
            Optional<String> symbol = row.text("SYMBOL");
            if (symbol.isPresent() && rank(row) < SHARE_SERIES.size()) {
                rows.merge(symbol.get().toUpperCase(Locale.ROOT), row,
                        (known, other) -> rank(other) < rank(known) ? other : known);
            }
        }
        if (columns == null || !columns.keySet().containsAll(List.of(neededColumns)) || rows.isEmpty()) {
            throw new IllegalArgumentException("The NSE daily file " + file + " does not have the expected columns");
        }
        return rows;
    }

    /** The place of the row's series; first for a file without series, last for one that is not a share. */
    private static int rank(Row row) {
        if (!row.columns().containsKey("SERIES")) {
            return 0;
        }
        int index = SHARE_SERIES.indexOf(row.text("SERIES").orElse(""));
        return index < 0 ? SHARE_SERIES.size() : index;
    }
}
