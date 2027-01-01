package com.stocknews.marketdata.us.finnhub;

import com.stocknews.sector.StockSymbolNormalizer;
import tools.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * US market data from Finnhub, the first source of US prices and ratios. Prices are reused for 15 minutes,
 * company details for a day. Fetches run one at a time and at most one call a second (the free plan allows 60 a
 * minute). After a rate limit no call is made for a minute, after a rejected key for an hour; saved rows are
 * returned meanwhile. Nothing here throws for a Finnhub failure.
 */
@Service
@Slf4j
public class FinnhubMarketDataService {
    static final Duration QUOTE_MAX_AGE = Duration.ofMinutes(15);
    static final Duration DETAILS_MAX_AGE = Duration.ofDays(1);
    private static final Duration RATE_LIMIT_PAUSE = Duration.ofMinutes(1);
    private static final Duration REJECTED_KEY_PAUSE = Duration.ofHours(1);
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    private final FinnhubMarketDataClient client;
    private final FinnhubMarketDataRepository repository;
    private final FinnhubRateLimiter rateLimiter;
    private final Clock clock;
    private final Object fetchLock = new Object();

    private volatile Instant pausedUntil = Instant.EPOCH;

    @Autowired
    public FinnhubMarketDataService(FinnhubMarketDataClient client, FinnhubMarketDataRepository repository,
                                    FinnhubRateLimiter rateLimiter) {
        this(client, repository, rateLimiter, Clock.systemDefaultZone());
    }

    FinnhubMarketDataService(FinnhubMarketDataClient client, FinnhubMarketDataRepository repository,
                             FinnhubRateLimiter rateLimiter, Clock clock) {
        this.client = client;
        this.repository = repository;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    /**
     * Price of one symbol; with {@code withDetails} also company name, industry, market cap and ratios (two more
     * Finnhub calls). Empty when Finnhub has no price and nothing is saved.
     */
    public Optional<FinnhubMarketData> getMarketData(String rawSymbol, boolean withDetails) {
        String symbol = StockSymbolNormalizer.normalize(List.of(rawSymbol)).getFirst();
        Optional<FinnhubMarketData> saved = repository.findBySymbol(symbol);
        if (isCurrent(saved, withDetails) || isPaused()) {
            return saved;
        }
        synchronized (fetchLock) {
            // Another request may have hit the limit while this one waited.
            if (isPaused()) {
                return saved;
            }
            try {
                return fetch(symbol, saved, withDetails);
            } catch (ResponseStatusException exception) {
                handleFailure(symbol, exception);
                return repository.findBySymbol(symbol);
            }
        }
    }

    /** The company profile alone, one call. Empty when Finnhub has none, does not answer or must not be called now. */
    Optional<JsonNode> fetchProfile(String symbol) {
        synchronized (fetchLock) {
            if (isPaused()) {
                return Optional.empty();
            }
            try {
                rateLimiter.awaitNextCall();
                return client.fetchProfile(symbol);
            } catch (ResponseStatusException exception) {
                handleFailure(symbol, exception);
                return Optional.empty();
            }
        }
    }

    private Optional<FinnhubMarketData> fetch(String symbol, Optional<FinnhubMarketData> saved, boolean withDetails) {
        FinnhubMarketData row = saved.orElseGet(FinnhubMarketData::new);
        row.setSymbol(symbol);
        if (!isYoungerThan(row.getUpdatedDate(), QUOTE_MAX_AGE)) {
            rateLimiter.awaitNextCall();
            Optional<JsonNode> quote = client.fetchQuote(symbol);
            if (quote.isEmpty()) {
                log.info("Finnhub has no price for {}", symbol);
                return saved;
            }
            applyQuote(row, quote.get());
            row.touch(LocalDateTime.now(clock));
            row = repository.saveAndFlush(row);
        }
        if (withDetails && !isYoungerThan(row.getDetailsUpdatedDate(), DETAILS_MAX_AGE)) {
            // The price is already saved, so a failure here still leaves it available.
            rateLimiter.awaitNextCall();
            Optional<JsonNode> profile = client.fetchProfile(symbol);
            rateLimiter.awaitNextCall();
            Optional<JsonNode> metrics = client.fetchMetrics(symbol);
            FinnhubMarketData target = row;
            profile.ifPresent(value -> applyProfile(target, value));
            metrics.ifPresent(value -> applyMetrics(target, value));
            removeForeignCurrencyAmounts(target);
            row.setDetailsUpdatedDate(LocalDateTime.now(clock));
            row = repository.saveAndFlush(row);
        }
        log.debug("Saved Finnhub market data for {}", symbol);
        return Optional.of(row);
    }

    private static void applyQuote(FinnhubMarketData row, JsonNode quote) {
        decimal(quote, "c", row::setPrice);
        decimal(quote, "d", row::setChange);
        decimal(quote, "dp", row::setChangePercentage);
        decimal(quote, "o", row::setOpen);
        decimal(quote, "h", row::setDayHigh);
        decimal(quote, "l", row::setDayLow);
        decimal(quote, "pc", row::setPreviousClose);
        row.setQuoteTime(quote.path("t").asLong(0));
    }

    private static void applyProfile(FinnhubMarketData row, JsonNode profile) {
        row.setCompanyName(profile.path("name").asString(null));
        row.setExchange(profile.path("exchange").asString(null));
        row.setIndustry(profile.path("finnhubIndustry").asString(null));
        row.setCurrency(profile.path("currency").asString(null));
        row.setWebsite(profile.path("weburl").asString(null));
        decimal(profile, "marketCapitalization", value -> row.setMarketCap(value.multiply(MILLION)));
    }

    private static void applyMetrics(FinnhubMarketData row, JsonNode metrics) {
        decimal(metrics, "peTTM", row::setPeRatio);
        decimal(metrics, "epsTTM", row::setEps);
        decimal(metrics, "beta", row::setBeta);
        decimal(metrics, "52WeekHigh", row::setWeek52High);
        decimal(metrics, "52WeekLow", row::setWeek52Low);
    }

    /**
     * For foreign listings Finnhub reports market cap, EPS and the 52-week range in the company's own currency,
     * while the price is in US dollars. Those amounts are dropped; ratios such as P/E and beta have no currency.
     */
    private static void removeForeignCurrencyAmounts(FinnhubMarketData row) {
        if (row.getCurrency() == null || "USD".equals(row.getCurrency())) {
            return;
        }
        row.setMarketCap(null);
        row.setEps(null);
        row.setWeek52High(null);
        row.setWeek52Low(null);
    }

    private static void decimal(JsonNode data, String field, Consumer<BigDecimal> setter) {
        JsonNode value = data.path(field);
        if (value.isNumber()) {
            setter.accept(value.decimalValue());
        }
    }

    private void handleFailure(String symbol, ResponseStatusException exception) {
        int status = exception.getStatusCode().value();
        if (status == HttpStatus.TOO_MANY_REQUESTS.value() || status == HttpStatus.SERVICE_UNAVAILABLE.value()) {
            Duration pause = status == HttpStatus.TOO_MANY_REQUESTS.value() ? RATE_LIMIT_PAUSE : REJECTED_KEY_PAUSE;
            pausedUntil = clock.instant().plus(pause);
            log.warn("Finnhub calls paused until {}: {}", pausedUntil, exception.getReason());
            return;
        }
        log.error("Finnhub market data failed for {}: status={}, reason={}; returning saved row if any",
                symbol, status, exception.getReason());
    }

    private boolean isCurrent(Optional<FinnhubMarketData> saved, boolean withDetails) {
        return saved.isPresent()
                && isYoungerThan(saved.get().getUpdatedDate(), QUOTE_MAX_AGE)
                && (!withDetails || isYoungerThan(saved.get().getDetailsUpdatedDate(), DETAILS_MAX_AGE));
    }

    private boolean isYoungerThan(LocalDateTime time, Duration age) {
        return time != null && time.isAfter(LocalDateTime.now(clock).minus(age));
    }

    /** True while no Finnhub call is made after a rate limit or a rejected key. */
    public boolean isPaused() {
        return clock.instant().isBefore(pausedUntil);
    }

    /** Whether a saved row (or null) has no price recent enough to reuse. */
    public boolean needsPrice(FinnhubMarketData saved) {
        return saved == null || !isYoungerThan(saved.getUpdatedDate(), QUOTE_MAX_AGE);
    }

    /** Whether a saved row (or null) has no company details recent enough to reuse. */
    public boolean needsDetails(FinnhubMarketData saved) {
        return saved == null || !isYoungerThan(saved.getDetailsUpdatedDate(), DETAILS_MAX_AGE);
    }
}
