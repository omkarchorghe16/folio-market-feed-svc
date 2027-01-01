package com.stocknews.marketdata.us.sec;

import com.stocknews.marketdata.BackgroundRefresher;
import com.stocknews.marketdata.BackgroundRefresher.Lane;
import com.stocknews.marketdata.us.finnhub.FinnhubCompanyProfileService;
import com.stocknews.marketdata.us.finnhub.FinnhubCompanyProfileService.CompanyProfile;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataRepository;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataRepository.FinnhubFigures;
import com.stocknews.marketdata.us.fmp.FmpStockProfileRepository;
import com.stocknews.marketdata.us.fmp.FmpStockProfileRepository.FmpFigures;
import com.stocknews.marketdata.us.sec.FundPortfolio.Company;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Sector and market value of the companies US ETFs hold: from what FMP and Finnhub have saved, and for the rest Finnhub's
 * company profile, fetched in the background with one call a company. Companies listed only outside the US come from a fixed list.
 */
@Service
public class CompanyFactsService {
    private static final String PROFILE = "company-profile";
    /** A company Finnhub does not know is not asked for again before this. */
    private static final Duration RETRY_AFTER = Duration.ofDays(1);

    private final UsCompanySymbols companySymbols;
    private final ForeignCompanies foreignCompanies;
    private final FmpStockProfileRepository fmpRepository;
    private final FinnhubMarketDataRepository finnhubRepository;
    private final FinnhubCompanyProfileService profileService;
    private final BackgroundRefresher refresher;

    @Autowired
    public CompanyFactsService(UsCompanySymbols companySymbols, ForeignCompanies foreignCompanies,
                               FmpStockProfileRepository fmpRepository, FinnhubMarketDataRepository finnhubRepository,
                               FinnhubCompanyProfileService profileService) {
        this(companySymbols, foreignCompanies, fmpRepository, finnhubRepository, profileService,
                Executors.newSingleThreadScheduledExecutor(), Clock.systemUTC());
    }

    CompanyFactsService(UsCompanySymbols companySymbols, ForeignCompanies foreignCompanies,
                        FmpStockProfileRepository fmpRepository, FinnhubMarketDataRepository finnhubRepository,
                        FinnhubCompanyProfileService profileService, ScheduledExecutorService executor, Clock clock) {
        this.companySymbols = companySymbols;
        this.foreignCompanies = foreignCompanies;
        this.fmpRepository = fmpRepository;
        this.finnhubRepository = finnhubRepository;
        this.profileService = profileService;
        this.refresher = new BackgroundRefresher(List.of(new Lane(PROFILE, 1, RETRY_AFTER, profileService::isAvailable,
                symbols -> {
                    profileService.fetch(symbols.getFirst());
                    return Map.of();
                })), executor, clock);
    }

    /** The facts of each company, and the companies still being looked up. */
    public record Lookup(Map<Company, CompanyFacts> facts, Set<Company> pending) {
    }

    public Lookup find(Collection<Company> companies) {
        Map<String, String> symbolsByName = companySymbols.findByNameKey();
        Set<String> listed = new HashSet<>(symbolsByName.values());
        Map<Company, String> symbols = new LinkedHashMap<>();
        companies.forEach(company -> symbolOf(company, symbolsByName, listed)
                .ifPresent(symbol -> symbols.put(company, symbol)));

        Map<String, CompanyFacts> known = findSaved(new HashSet<>(symbols.values()));
        Map<Company, CompanyFacts> facts = new HashMap<>();
        companies.forEach(company -> facts.put(company, fill(known.get(symbols.get(company)),
                foreignCompanies.find(UsCompanyNames.key(company.name())))));

        List<String> missing = symbols.entrySet().stream()
                .filter(entry -> !facts.get(entry.getKey()).isComplete())
                .map(Map.Entry::getValue).distinct().toList();
        refresher.request(Map.of(PROFILE, profileService.withoutCurrent(missing)));
        Set<String> pending = new HashSet<>(refresher.pending(missing));
        return new Lookup(facts, symbols.entrySet().stream().filter(entry -> pending.contains(entry.getValue()))
                .map(Map.Entry::getKey).collect(Collectors.toSet()));
    }

    @PreDestroy
    void shutDown() {
        refresher.shutDown();
    }

    /** By name. A ticker alone can be one of another country, so it counts only beside a CUSIP, which US securities have. */
    private static Optional<String> symbolOf(Company company, Map<String, String> symbolsByName, Set<String> listed) {
        String byName = symbolsByName.get(UsCompanyNames.key(company.name()));
        if (byName != null || company.ids().stream().noneMatch(id -> id.startsWith("CUSIP:"))) {
            return Optional.ofNullable(byName);
        }
        return company.ids().stream().filter(id -> id.startsWith("TICKER:")).map(id -> id.substring("TICKER:".length()))
                .filter(listed::contains).findFirst();
    }

    private Map<String, CompanyFacts> findSaved(Set<String> symbols) {
        Map<String, CompanyFacts> facts = new HashMap<>();
        if (symbols.isEmpty()) {
            return facts;
        }
        Map<String, FmpFigures> fmp = bySymbol(fmpRepository.findFiguresBySymbolIn(symbols), FmpFigures::symbol);
        Map<String, FinnhubFigures> finnhub =
                bySymbol(finnhubRepository.findFiguresBySymbolIn(symbols), FinnhubFigures::symbol);
        Map<String, CompanyProfile> profiles = profileService.findSaved(symbols);
        for (String symbol : symbols) {
            Optional<FmpFigures> first = Optional.ofNullable(fmp.get(symbol));
            Optional<FinnhubFigures> second = Optional.ofNullable(finnhub.get(symbol));
            Optional<CompanyProfile> third = Optional.ofNullable(profiles.get(symbol));
            facts.put(symbol, new CompanyFacts(
                    firstText(first.map(FmpFigures::sector), second.map(FinnhubFigures::industry),
                            third.map(CompanyProfile::industry)),
                    firstAmount(first.map(FmpFigures::marketCap), second.map(FinnhubFigures::marketCap),
                            third.map(CompanyProfile::marketCapInDollars)),
                    null));
        }
        return facts;
    }

    private static CompanyFacts fill(CompanyFacts provided, CompanyFacts listed) {
        if (provided == null || listed == null) {
            return Objects.requireNonNullElse(provided == null ? listed : provided, CompanyFacts.NONE);
        }
        return new CompanyFacts(provided.sector() == null ? listed.sector() : provided.sector(), provided.marketCap(),
                provided.marketCap() == null ? listed.size() : null);
    }

    @SafeVarargs
    private static String firstText(Optional<String>... texts) {
        // Finnhub writes N/A for a company without an industry.
        return Stream.of(texts).flatMap(Optional::stream).filter(text -> !text.isBlank() && !"N/A".equals(text))
                .findFirst().orElse(null);
    }

    @SafeVarargs
    private static BigDecimal firstAmount(Optional<BigDecimal>... amounts) {
        return Stream.of(amounts).flatMap(Optional::stream).filter(amount -> amount.signum() > 0).findFirst().orElse(null);
    }

    private static <T> Map<String, T> bySymbol(List<T> rows, Function<T, String> symbol) {
        return rows.stream().collect(Collectors.toMap(symbol, Function.identity()));
    }
}
