package com.stocknews.marketdata.dates;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Optional;

/** Reads the dates of the providers. */
final class StockDates {
    static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE;
    /** 02-Jan-2027, as NSE writes it. */
    static final DateTimeFormatter NSE = new DateTimeFormatterBuilder().parseCaseInsensitive()
            .appendPattern("dd-MMM-yyyy").toFormatter(Locale.ENGLISH);

    private StockDates() {
    }

    static Optional<LocalDate> parse(String text, DateTimeFormatter format) {
        try {
            return Optional.of(LocalDate.parse(text.trim(), format));
        } catch (DateTimeParseException exception) {
            return Optional.empty();
        }
    }
}
