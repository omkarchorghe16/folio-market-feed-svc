package com.stocknews.marketdata.symbols;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** Finds the symbols a person means while typing a ticker or a company name. */
public final class SymbolSearch {
    private static final int NO_MATCH = Integer.MAX_VALUE;

    private record Ranked(ListedSymbolRow row, int rank) {
    }

    private SymbolSearch() {
    }

    /**
     * Rows whose ticker or name contains {@code query} (ignoring case), best matches first: exact ticker, ticker prefix, name
     * prefix, word prefix, any other match, and last a match that ignores spaces and punctuation (E-Mudhra finds EMUDHRA).
     *
     * @param query blank returns every row ordered by ticker
     * @param limit null returns all matches
     */
    public static List<ListedSymbolRow> search(Stream<ListedSymbolRow> rows, String query, Integer limit) {
        String needle = query == null ? "" : query.trim().toUpperCase(Locale.ROOT);
        String compactNeedle = compact(needle);
        Stream<ListedSymbolRow> matches = rows
                .map(row -> new Ranked(row, needle.isEmpty() ? 0 : rank(row, needle, compactNeedle)))
                .filter(ranked -> ranked.rank() < NO_MATCH)
                .sorted(Comparator.comparingInt(Ranked::rank).thenComparing(ranked -> ranked.row().symbol()))
                .map(Ranked::row);
        return (limit == null ? matches : matches.limit(limit)).toList();
    }

    private static int rank(ListedSymbolRow row, String needle, String compactNeedle) {
        String ticker = row.symbol();
        String name = row.name() == null ? "" : row.name().toUpperCase(Locale.ROOT);
        if (ticker.equals(needle)) {
            return 0;
        }
        if (ticker.startsWith(needle)) {
            return 1;
        }
        if (name.startsWith(needle)) {
            return 2;
        }
        if (name.contains(" " + needle)) {
            return 3;
        }
        if (ticker.contains(needle) || name.contains(needle)) {
            return 4;
        }
        if (!compactNeedle.isEmpty()
                && (compact(ticker).contains(compactNeedle) || compact(name).contains(compactNeedle))) {
            return 5;
        }
        return NO_MATCH;
    }

    /** Letters and digits only. A plain loop, as it runs for every row on every search. */
    private static String compact(String text) {
        StringBuilder letters = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            if (Character.isLetterOrDigit(text.charAt(i))) {
                letters.append(text.charAt(i));
            }
        }
        return letters.toString();
    }
}
