package com.stocknews.holdingsfile;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersonalDetailsTest {
    private static String cleanCsv(String csv, String... names) {
        return PersonalDetails.clean(DelimitedText.read(csv.getBytes(StandardCharsets.UTF_8), 100), List.of(names));
    }

    @Test
    void dropsWhatStandsAboveTheTableAndColumnsAboutTheAccount() {
        String cleaned = cleanCsv("""
                Test Person,AB1234
                Statement of holdings
                Account Number,Account Name,Symbol,Description,Quantity,Tax cost
                Z12345678,Joint WROS,CHIP,"Chip Maker, Inc",10,"1,000.50"
                """);
        assertEquals("Symbol\tDescription\tQuantity\tTax cost\nCHIP\tChip Maker, Inc\t10\t1,000.50\n", cleaned);
    }

    @Test
    void takesPersonalDetailsOutOfText() {
        String cleaned = PersonalDetails.clean("""
                Name : Test Person
                Mr Test Person
                Client ID: AB1234   PAN: ABCDE1234F
                statement for person, test on request
                write to someone.else@example.com or +91 98765 43210 or (555) 010-1234
                Folio 1234567890123456 and XXXX1234 and 123-45-6789 and ABCDE1234F
                """, List.of("Test Person"));
        for (String secret : List.of("Test", "AB1234", "ABCDE1234F", "example", "98765", "010-1234", "1234567890123456", "XXXX1234", "6789")) {
            assertFalse(cleaned.contains(secret), secret + " in " + cleaned);
        }
    }

    @Test
    void keepsCompaniesAndAmounts() {
        String text = """
                INE002A01018 Mrs Bectors Food 10 1500.25 15002.50
                Mrs Bectors Food
                Dr Reddys Laboratories 100 200 1500
                State Bank of India - EQ 5 600 +123 4567 150.25
                Scrip name: Chip Maker 250 1234567890.50
                """;
        assertEquals(text, PersonalDetails.clean(text, List.of("Bank", "State Person")));
    }

    @Test
    void readsOtherSeparatorsAndOldEncodings() {
        assertEquals(List.of(List.of("A", "x;\"y\""), List.of("é", "")),
                DelimitedText.read("A;\"x;\"\"y\"\"\"\r\né;".getBytes(java.nio.charset.Charset.forName("windows-1252")), 10));
        assertTrue(DelimitedText.read("\uFEFFSymbol\tQty".getBytes(StandardCharsets.UTF_8), 10).getFirst().contains("Symbol"));
    }
}
