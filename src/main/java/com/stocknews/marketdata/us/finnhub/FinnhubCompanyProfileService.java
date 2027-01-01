package com.stocknews.marketdata.us.finnhub;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Industry and market value of companies, one Finnhub call each, kept for a month in {@code finnhub_stock_profiles}. */
@Service
@RequiredArgsConstructor
public class FinnhubCompanyProfileService {
    private static final int KEPT_DAYS = 30;
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);
    /**
     * What one unit is worth in US dollars, roughly (December 2026). Finnhub gives the market value in the company's own
     * currency, and it is only used to tell a large company from a small one.
     */
    private static final Map<String, BigDecimal> DOLLARS = Map.ofEntries(
            Map.entry("USD", BigDecimal.ONE), Map.entry("EUR", new BigDecimal("1.15")),
            Map.entry("GBP", new BigDecimal("1.3")), Map.entry("CHF", new BigDecimal("1.2")),
            Map.entry("CAD", new BigDecimal("0.72")), Map.entry("AUD", new BigDecimal("0.66")),
            Map.entry("JPY", new BigDecimal("0.0065")), Map.entry("CNY", new BigDecimal("0.14")),
            Map.entry("HKD", new BigDecimal("0.128")), Map.entry("TWD", new BigDecimal("0.032")),
            Map.entry("KRW", new BigDecimal("0.0007")), Map.entry("INR", new BigDecimal("0.011")),
            Map.entry("ILS", new BigDecimal("0.3")), Map.entry("SEK", new BigDecimal("0.105")),
            Map.entry("NOK", new BigDecimal("0.1")), Map.entry("DKK", new BigDecimal("0.155")),
            Map.entry("SGD", new BigDecimal("0.77")), Map.entry("BRL", new BigDecimal("0.18")),
            Map.entry("MXN", new BigDecimal("0.055")));

    private final FinnhubMarketDataService marketDataService;
    private final FinnhubStockProfileRepository repository;

    /** marketCapInDollars is rough for a company with another currency, and null when that currency is not known. */
    public record CompanyProfile(String symbol, String industry, BigDecimal marketCapInDollars) {
    }

    /** False while Finnhub must not be called, after a limit or a rejected key. */
    public boolean isAvailable() {
        return !marketDataService.isPaused();
    }

    public Map<String, CompanyProfile> findSaved(Collection<String> symbols) {
        return repository.findFiguresBySymbolIn(symbols).stream()
                .map(row -> new CompanyProfile(row.symbol(), row.industry(),
                        toDollars(row.marketCapitalization(), row.currency())))
                .collect(Collectors.toMap(CompanyProfile::symbol, Function.identity()));
    }

    /** The symbols that have no saved profile, or one that is too old. */
    public List<String> withoutCurrent(List<String> symbols) {
        if (symbols.isEmpty()) {
            return List.of();
        }
        LocalDateTime oldest = LocalDateTime.now().minusDays(KEPT_DAYS);
        Set<String> current = new HashSet<>();
        repository.findFiguresBySymbolIn(symbols).stream().filter(row -> row.updatedAt().isAfter(oldest))
                .forEach(row -> current.add(row.symbol()));
        return symbols.stream().filter(symbol -> !current.contains(symbol)).toList();
    }

    /** Fetches and saves one profile; nothing changes when Finnhub has none or does not answer. */
    public void fetch(String symbol) {
        marketDataService.fetchProfile(symbol).ifPresent(profile -> {
            FinnhubStockProfile row = repository.findAllBySymbolIn(List.of(symbol)).stream().findFirst()
                    .orElseGet(FinnhubStockProfile::new);
            row.setSymbol(symbol);
            row.setName(text(profile, "name"));
            row.setCountry(text(profile, "country"));
            row.setCurrency(text(profile, "currency"));
            row.setExchange(text(profile, "exchange"));
            row.setIndustry(text(profile, "finnhubIndustry"));
            row.setWebsite(text(profile, "weburl"));
            JsonNode value = profile.path("marketCapitalization");
            row.setMarketCapitalization(value.isNumber() ? value.decimalValue() : null);
            row.setUpdatedAt(LocalDateTime.now());
            repository.save(row);
        });
    }

    private static BigDecimal toDollars(BigDecimal millions, String currency) {
        BigDecimal dollars = currency == null ? null : DOLLARS.get(currency);
        return millions == null || dollars == null ? null : millions.multiply(MILLION).multiply(dollars);
    }

    private static String text(JsonNode profile, String field) {
        return profile.path(field).asString(null);
    }
}
