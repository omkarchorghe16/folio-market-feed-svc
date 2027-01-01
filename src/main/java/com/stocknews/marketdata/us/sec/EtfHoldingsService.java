package com.stocknews.marketdata.us.sec;

import com.stocknews.marketdata.BackgroundRefresher;
import com.stocknews.marketdata.BackgroundRefresher.Lane;
import com.stocknews.marketdata.us.sec.CompanyFactsService.Lookup;
import com.stocknews.marketdata.us.sec.EtfHoldingsDtos.EtfCompany;
import com.stocknews.marketdata.us.sec.EtfHoldingsDtos.EtfHoldingsResponse;
import com.stocknews.marketdata.us.sec.EtfHoldingsDtos.EtfHoldingsRow;
import com.stocknews.marketdata.us.sec.EtfHoldingsDtos.EtfHoldingsStatus;
import com.stocknews.marketdata.us.sec.FundPortfolio.Company;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Function;
import java.util.stream.Collectors;

/** What US ETFs hold: saved portfolios at once, missing and old ones read from the SEC one at a time in the background. */
@Service
@Slf4j
public class EtfHoldingsService {
    private static final String PORTFOLIO = "etf-portfolio";
    /** One that failed is not asked for again before this. */
    static final Duration RETRY_AFTER = Duration.ofHours(1);
    private static final TypeReference<List<Company>> COMPANIES = new TypeReference<>() {
    };

    private final SecEdgarClient secEdgarClient;
    private final SecEtfPortfolioRepository repository;
    private final CompanyFactsService companyFactsService;
    private final SecProperties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final BackgroundRefresher refresher;

    @Autowired
    public EtfHoldingsService(SecEdgarClient secEdgarClient, SecEtfPortfolioRepository repository,
                              CompanyFactsService companyFactsService, SecProperties properties,
                              ObjectMapper objectMapper) {
        this(secEdgarClient, repository, companyFactsService, properties, objectMapper, Executors.newSingleThreadScheduledExecutor(),
                Clock.systemUTC());
    }

    EtfHoldingsService(SecEdgarClient secEdgarClient, SecEtfPortfolioRepository repository,
                       CompanyFactsService companyFactsService, SecProperties properties, ObjectMapper objectMapper,
                       ScheduledExecutorService executor, Clock clock) {
        this.secEdgarClient = secEdgarClient;
        this.repository = repository;
        this.companyFactsService = companyFactsService;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.refresher = new BackgroundRefresher(
                List.of(new Lane(PORTFOLIO, 1, RETRY_AFTER, () -> true, this::refresh)), executor, clock);
    }

    public EtfHoldingsResponse getHoldings(List<String> requested) {
        List<String> symbols = requested.stream().map(symbol -> symbol.trim().toUpperCase(Locale.ROOT)).distinct().toList();
        Map<String, SecEtfPortfolio> saved = findSaved(symbols);
        if (properties.isConfigured()) {
            Instant oldest = clock.instant().minus(Duration.ofDays(properties.getRefreshDays()));
            refresher.request(Map.of(PORTFOLIO, symbols.stream()
                    .filter(symbol -> !saved.containsKey(symbol) || saved.get(symbol).getFetchedAt().isBefore(oldest))
                    .toList()));
        }
        Set<String> pending = new HashSet<>(refresher.pending(symbols));
        // One that was saved between the first look and this one is no longer pending, so it is read again.
        Map<String, SecEtfPortfolio> latest = saved.size() == symbols.size() ? saved : findSaved(symbols);
        Map<String, List<Company>> companies = new HashMap<>();
        latest.forEach((symbol, portfolio) ->
                companies.put(symbol, objectMapper.readValue(portfolio.getCompanies(), COMPANIES)));
        Lookup lookup = companyFactsService.find(companies.values().stream().flatMap(List::stream)
                .sorted(Comparator.comparing(Company::weightPercent).reversed()).toList());
        return new EtfHoldingsResponse(
                symbols.stream().map(symbol -> toRow(symbol, latest.get(symbol), pending.contains(symbol),
                        companies.getOrDefault(symbol, List.of()), lookup)).toList(),
                symbols.stream().filter(symbol -> pending.contains(symbol)
                        || companies.getOrDefault(symbol, List.of()).stream().anyMatch(lookup.pending()::contains)).toList());
    }

    @PreDestroy
    void shutDown() {
        refresher.shutDown();
    }

    private Map<String, SecEtfPortfolio> findSaved(List<String> symbols) {
        return repository.findAllById(symbols).stream()
                .collect(Collectors.toMap(SecEtfPortfolio::getSymbol, Function.identity()));
    }

    private Map<String, List<String>> refresh(List<String> symbols) {
        for (String symbol : symbols) {
            try {
                String series = secEdgarClient.fetchSeriesBySymbol().get(symbol);
                save(symbol, series == null ? FundPortfolio.NONE : secEdgarClient.fetchPortfolio(series));
            } catch (SecSourceException exception) {
                // The saved portfolio, if any, stays; the outbound call log has the status.
                log.warn("ETF portfolio not read: symbol={} reason={}", symbol, exception.getMessage());
            }
        }
        return Map.of();
    }

    private void save(String symbol, FundPortfolio portfolio) {
        SecEtfPortfolio row = repository.findById(symbol).orElseGet(SecEtfPortfolio::new);
        row.setSymbol(symbol);
        row.setReportDate(portfolio.reportDate());
        row.setCompanies(objectMapper.writeValueAsString(portfolio.companies()));
        row.setFetchedAt(clock.instant());
        row.touch(LocalDateTime.now(clock));
        repository.save(row);
    }

    private EtfHoldingsRow toRow(String symbol, SecEtfPortfolio saved, boolean isPending, List<Company> held, Lookup lookup) {
        if (saved == null) {
            EtfHoldingsStatus status = isPending ? EtfHoldingsStatus.LOADING
                    : properties.isConfigured() ? EtfHoldingsStatus.UNAVAILABLE : EtfHoldingsStatus.NOT_SET_UP;
            return new EtfHoldingsRow(symbol, status, null, List.of());
        }
        List<EtfCompany> companies = held.stream().map(company -> {
            CompanyFacts facts = lookup.facts().getOrDefault(company, CompanyFacts.NONE);
            return new EtfCompany(company.name(), company.ids(), company.weightPercent(), facts.sector(), facts.marketCap(),
                    facts.size());
        }).toList();
        return new EtfHoldingsRow(symbol, companies.isEmpty() ? EtfHoldingsStatus.NO_COMPANIES : EtfHoldingsStatus.READY,
                saved.getReportDate(), companies);
    }
}
