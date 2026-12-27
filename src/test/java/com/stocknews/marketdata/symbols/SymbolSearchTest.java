package com.stocknews.marketdata.symbols;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SymbolSearchTest {
    private static final List<ListedSymbolRow> ROWS = List.of(
            row("CONTACT", "Contact Limited"), row("TACTICAL", "Some Other Company"), row("TAC", "TAC Infosec Limited"),
            row("EMUDHRA", "eMudhra Limited"), row("ZZZ", null), row("M&M", "Mahindra & Mahindra Limited"));

    @Test
    void exactTickerComesFirstThenPrefixThenContains() {
        assertEquals(List.of("TAC", "TACTICAL", "CONTACT"), search("tac"));
    }

    @Test
    void spacesAndPunctuationDoNotHideAMatch() {
        assertEquals(List.of("EMUDHRA"), search("E-Mudhra"));
        assertEquals(List.of("EMUDHRA"), search("e mudhra"));
        assertEquals(List.of("M&M"), search("mahindra mahindra"));
        assertEquals(List.of(), search("--"));
    }

    @Test
    void aBlankSearchListsEverythingByTicker() {
        assertEquals(List.of("CONTACT", "EMUDHRA"),
                SymbolSearch.search(ROWS.stream(), " ", 2).stream().map(ListedSymbolRow::symbol).toList());
    }

    private static List<String> search(String query) {
        return SymbolSearch.search(ROWS.stream(), query, null).stream().map(ListedSymbolRow::symbol).toList();
    }

    private static ListedSymbolRow row(String symbol, String name) {
        return new ListedSymbolRow(symbol, name, false, "NSE", null, null);
    }
}
