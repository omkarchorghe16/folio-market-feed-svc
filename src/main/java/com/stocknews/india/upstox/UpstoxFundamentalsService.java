package com.stocknews.india.upstox;

import com.stocknews.config.UpstoxProperties;
import com.stocknews.india.IndiaSymbols;
import com.stocknews.india.upstox.UpstoxFundamentalsClient.CompanyProfile;
import com.stocknews.india.upstox.UpstoxFundamentalsClient.KeyRatios;
import com.stocknews.india.upstox.UpstoxInstrumentRegistry.Instrument;
import com.stocknews.model.UpstoxStockFundamentals;
import com.stocknews.repository.UpstoxStockFundamentalsRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Upstox fundamentals of NSE stocks, saved to PostgreSQL and refreshed after
 * {@code upstox.fundamentals-refresh-minutes}. Fetches run one at a time, so after a rate limit or a refused
 * token no further call is made for {@code upstox.fundamentals-pause-minutes}; saved rows are returned meanwhile.
 * Nothing here throws for a bad symbol or an Upstox failure.
 */
@Service
@Slf4j
public class UpstoxFundamentalsService {
    /** ISINs of company shares start with INE; funds and ETFs (INF...) have no company ratios. */
    private static final String COMPANY_ISIN_PREFIX = "INE";

    private final UpstoxFundamentalsClient fundamentalsClient;
    private final UpstoxInstrumentRegistry instrumentRegistry;
    private final UpstoxStockFundamentalsRepository repository;
    private final UpstoxProperties upstoxProperties;
    private final Clock clock;
    private final Object fetchLock = new Object();

    private volatile Instant pausedUntil = Instant.EPOCH;

    @Autowired
    public UpstoxFundamentalsService(UpstoxFundamentalsClient fundamentalsClient,
                                     UpstoxInstrumentRegistry instrumentRegistry,
                                     UpstoxStockFundamentalsRepository repository, UpstoxProperties upstoxProperties) {
        this(fundamentalsClient, instrumentRegistry, repository, upstoxProperties, Clock.systemDefaultZone());
    }

    UpstoxFundamentalsService(UpstoxFundamentalsClient fundamentalsClient, UpstoxInstrumentRegistry instrumentRegistry,
                              UpstoxStockFundamentalsRepository repository, UpstoxProperties upstoxProperties,
                              Clock clock) {
        this.fundamentalsClient = fundamentalsClient;
        this.instrumentRegistry = instrumentRegistry;
        this.repository = repository;
        this.upstoxProperties = upstoxProperties;
        this.clock = clock;
    }

    /** Empty when the symbol is not an NSE company share, or Upstox has nothing and nothing is saved. */
    public Optional<UpstoxStockFundamentals> getFundamentals(String rawSymbol) {
        Optional<String> symbol = IndiaSymbols.normalize(rawSymbol, "Upstox fundamentals");
        if (symbol.isEmpty()) {
            return Optional.empty();
        }
        Optional<UpstoxStockFundamentals> saved = repository.findBySymbol(symbol.get());
        if (saved.filter(this::isFresh).isPresent() || isPaused()) {
            return saved;
        }
        synchronized (fetchLock) {
            // Another request may have hit the limit while this one waited.
            if (isPaused()) {
                return saved;
            }
            try {
                return fetch(symbol.get(), saved);
            } catch (ResponseStatusException exception) {
                handleFailure(symbol.get(), exception);
                return saved;
            }
        }
    }

    private Optional<UpstoxStockFundamentals> fetch(String symbol, Optional<UpstoxStockFundamentals> saved) {
        Optional<String> isin = instrumentRegistry.find("NSE", symbol)
                .map(Instrument::isin)
                .filter(value -> value.startsWith(COMPANY_ISIN_PREFIX));
        if (isin.isEmpty()) {
            log.debug("Upstox fundamentals skipped for {}: not an NSE company share", symbol);
            return saved;
        }
        Optional<KeyRatios> ratios = fundamentalsClient.fetchKeyRatios(isin.get());
        Optional<CompanyProfile> profile = fundamentalsClient.fetchProfile(isin.get());
        if (ratios.isEmpty() && profile.isEmpty()) {
            log.info("Upstox has no fundamentals for {}", symbol);
            return saved;
        }
        UpstoxStockFundamentals row = saved.orElseGet(UpstoxStockFundamentals::new);
        row.setSymbol(symbol);
        row.setIsin(isin.get());
        profile.ifPresent(value -> {
            row.setSector(value.sector());
            row.setCompanyProfile(value.description());
        });
        ratios.ifPresent(value -> {
            row.setPeRatio(value.values().get("P/E"));
            row.setPriceToBook(value.values().get("P/B"));
            row.setRoe(value.values().get("ROE"));
            row.setRoa(value.values().get("ROA"));
            row.setRoce(value.values().get("ROCE"));
            row.setEvToEbitda(value.values().get("EV/EBITDA"));
            row.setQuickRatio(value.values().get("Quick Ratio"));
        });
        row.touch(LocalDateTime.now(clock));
        UpstoxStockFundamentals stored = repository.saveAndFlush(row);
        log.info("Saved Upstox fundamentals for {} to PostgreSQL ({})", symbol, saved.isEmpty() ? "created" : "updated");
        return Optional.of(stored);
    }

    private void handleFailure(String symbol, ResponseStatusException exception) {
        int status = exception.getStatusCode().value();
        if (status == HttpStatus.TOO_MANY_REQUESTS.value() || status == HttpStatus.SERVICE_UNAVAILABLE.value()) {
            pausedUntil = clock.instant()
                    .plus(Duration.ofMinutes(Math.max(upstoxProperties.getFundamentalsPauseMinutes(), 1)));
            log.warn("Upstox fundamentals paused until {}: {}", pausedUntil, exception.getReason());
            return;
        }
        log.error("Upstox fundamentals failed for {}: status={}, reason={}; returning saved row if any",
                symbol, status, exception.getReason());
    }

    private boolean isPaused() {
        return clock.instant().isBefore(pausedUntil);
    }

    private boolean isFresh(UpstoxStockFundamentals row) {
        return row.getUpdatedDate() != null && row.getUpdatedDate()
                .isAfter(LocalDateTime.now(clock).minusMinutes(upstoxProperties.getFundamentalsRefreshMinutes()));
    }
}
