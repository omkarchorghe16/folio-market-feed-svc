package com.stocknews.marketdata.us.sec;

import com.stocknews.marketdata.us.sec.CompanyFacts.CompanySize;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Sector and rough size of companies listed only outside the US, which the free plans of the providers do not cover. The list
 * is kept by hand in foreign-companies.csv; add a company there when the Portfolio page shows it as not known.
 */
@Component
class ForeignCompanies {
    private static final String FILE = "foreign-companies.csv";
    private final Map<String, CompanyFacts> factsByNameKey = read();

    /** Null when the company is not in the list. */
    CompanyFacts find(String nameKey) {
        return factsByNameKey.get(nameKey);
    }

    private static Map<String, CompanyFacts> read() {
        try {
            return new ClassPathResource(FILE).getContentAsString(StandardCharsets.UTF_8).lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("#"))
                    .map(line -> line.split(";"))
                    .collect(Collectors.toUnmodifiableMap(cells -> UsCompanyNames.key(cells[0]),
                            cells -> new CompanyFacts(cells[1], null, CompanySize.valueOf(cells[2]))));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
