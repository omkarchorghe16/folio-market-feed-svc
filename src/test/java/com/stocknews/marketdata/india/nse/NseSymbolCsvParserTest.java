package com.stocknews.marketdata.india.nse;

import com.stocknews.marketdata.symbols.ListedSymbolRow;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NseSymbolCsvParserTest {

    @Test
    void parsesEquityListWithPaddedHeadersAndQuotedNames() {
        List<ListedSymbolRow> symbols = NseSymbolCsvParser.parse(NseSymbolFixtures.EQUITY_CSV, NseSymbolFile.EQUITY);

        assertEquals(4, symbols.size());
        assertEquals(new ListedSymbolRow("RELIANCE", "Reliance Industries Limited", false, "NSE", "EQ", "INE002A01018"),
                symbols.get(0));
        assertEquals("Jio Financial Services Limited, Mumbai", symbols.get(3).name());
    }

    @Test
    void parsesEtfListUsingSecurityName() {
        List<ListedSymbolRow> symbols = NseSymbolCsvParser.parse(NseSymbolFixtures.ETF_CSV, NseSymbolFile.ETF);

        assertEquals(2, symbols.size());
        assertEquals("NIFTYBEES", symbols.get(0).symbol());
        assertEquals("Nippon India ETF Nifty 50 BeES", symbols.get(0).name());
        assertEquals("INF204KB14I2", symbols.get(0).isin());
        assertNull(symbols.get(0).series());
    }

    @Test
    void parsesSmallCompanyListWithItsOwnHeaders() {
        assertEquals(List.of(new ListedSymbolRow("TAC", "TAC Infosec Limited", false, "NSE", "SM", "INE0SOY01013")),
                NseSymbolCsvParser.parse(NseSymbolFixtures.SME_CSV, NseSymbolFile.SME));
    }

    @Test
    void handlesByteOrderMarkAndEscapedQuotes() {
        String csv = "﻿SYMBOL,NAME OF COMPANY\nABC,\"The \"\"ABC\"\" Co\"\n";

        List<ListedSymbolRow> symbols = NseSymbolCsvParser.parse(csv, NseSymbolFile.EQUITY);

        assertEquals("The \"ABC\" Co", symbols.get(0).name());
    }

    @Test
    void rejectsEmptyFileHtmlPageAndHeaderOnlyFile() {
        assertThrows(IllegalArgumentException.class, () -> NseSymbolCsvParser.parse("  ", NseSymbolFile.EQUITY));
        assertThrows(IllegalArgumentException.class,
                () -> NseSymbolCsvParser.parse("<html>Access Denied</html>", NseSymbolFile.EQUITY));
        assertThrows(IllegalArgumentException.class,
                () -> NseSymbolCsvParser.parse("SYMBOL,NAME OF COMPANY\n", NseSymbolFile.EQUITY));
    }
}
