package com.stocknews.ipo;

import com.stocknews.marketdata.india.upstox.UpstoxIpoClient;
import com.stocknews.marketdata.india.upstox.UpstoxMarketDataClient;
import com.stocknews.marketdata.us.finnhub.FinnhubIpoClient;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The IPO page's data: the US calendar (Finnhub) and the India lists and details (Upstox). Answers are reused for
 * {@code ipo.cache-minutes}, and provider calls are made one at a time, so the page cannot use up a provider's limit.
 * A failed call is not cached and reaches the caller as an error.
 */
@Service
@Slf4j
public class IpoService {
    /** The longest US calendar range one request may ask for. */
    static final int MAX_US_RANGE_DAYS = 366;

    /** Most answers kept at once: the lists are few, the details one per IPO opened. */
    private static final int MAX_CACHED_ANSWERS = 500;

    private final FinnhubIpoClient finnhubIpoClient;
    private final FinnhubMarketDataClient finnhubMarketDataClient;
    private final UpstoxIpoClient upstoxIpoClient;
    private final UpstoxMarketDataClient upstoxMarketDataClient;
    private final IpoProperties properties;
    private final Clock clock;
    private final Cache<String, Object> cache;

    @Autowired
    public IpoService(FinnhubIpoClient finnhubIpoClient, FinnhubMarketDataClient finnhubMarketDataClient,
                      UpstoxIpoClient upstoxIpoClient, UpstoxMarketDataClient upstoxMarketDataClient,
                      IpoProperties properties, MeterRegistry meters) {
        this(finnhubIpoClient, finnhubMarketDataClient, upstoxIpoClient, upstoxMarketDataClient, properties,
                Clock.systemUTC(), meters);
    }

    IpoService(FinnhubIpoClient finnhubIpoClient, FinnhubMarketDataClient finnhubMarketDataClient,
               UpstoxIpoClient upstoxIpoClient, UpstoxMarketDataClient upstoxMarketDataClient,
               IpoProperties properties, Clock clock) {
        this(finnhubIpoClient, finnhubMarketDataClient, upstoxIpoClient, upstoxMarketDataClient, properties, clock, null);
    }

    private IpoService(FinnhubIpoClient finnhubIpoClient, FinnhubMarketDataClient finnhubMarketDataClient,
                       UpstoxIpoClient upstoxIpoClient, UpstoxMarketDataClient upstoxMarketDataClient,
                       IpoProperties properties, Clock clock, MeterRegistry meters) {
        this.finnhubIpoClient = finnhubIpoClient;
        this.finnhubMarketDataClient = finnhubMarketDataClient;
        this.upstoxIpoClient = upstoxIpoClient;
        this.upstoxMarketDataClient = upstoxMarketDataClient;
        this.properties = properties;
        this.clock = clock;
        // Entries leave after ipo.cache-minutes and the cache never holds more than MAX_CACHED_ANSWERS, so the details of
        // many IPOs cannot grow it without end. The clock is the ticker, so a test can move time.
        this.cache = Caffeine.newBuilder().expireAfterWrite(Duration.ofMinutes(properties.getCacheMinutes()))
                .maximumSize(MAX_CACHED_ANSWERS)
                .ticker(() -> Duration.between(Instant.EPOCH, clock.instant()).toNanos())
                .recordStats().build();
        if (meters != null) {
            CaffeineCacheMetrics.monitor(meters, cache, "ipo");
        }
    }

    /** The US calendar from {@code from} to {@code to}; a missing date falls back to the configured window. */
    public List<IpoListing> listUsIpos(LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now(clock);
        LocalDate start = from != null ? from : today.minusDays(properties.getUsDaysBack());
        LocalDate end = to != null ? to : today.plusDays(properties.getUsDaysAhead());
        if (end.isBefore(start) || ChronoUnit.DAYS.between(start, end) > MAX_US_RANGE_DAYS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "from must be on or before to, at most " + MAX_US_RANGE_DAYS + " days apart");
        }
        return cached("us:" + start + ":" + end, () -> finnhubIpoClient.fetchCalendar(start, end));
    }

    /** Profile and latest quote of a US IPO's symbol; empty when Finnhub has neither. */
    public Optional<UsIpoDetail> getUsIpoDetail(String symbol) {
        String key = symbol.toUpperCase(java.util.Locale.ROOT);
        return cached("us-detail:" + key, () -> {
            JsonNode profile = finnhubMarketDataClient.fetchProfile(key).orElse(null);
            JsonNode quote = finnhubMarketDataClient.fetchQuote(key).orElse(null);
            if (profile == null && quote == null) {
                return Optional.<UsIpoDetail>empty();
            }
            JsonNode company = profile == null ? com.fasterxml.jackson.databind.node.MissingNode.getInstance() : profile;
            JsonNode price = quote == null ? com.fasterxml.jackson.databind.node.MissingNode.getInstance() : quote;
            return Optional.of(new UsIpoDetail(key, text(company.path("name")), text(company.path("weburl")),
                    text(company.path("logo")), text(company.path("country")), text(company.path("finnhubIndustry")),
                    date(company.path("ipo")), decimal(company.path("marketCapitalization")),
                    decimal(price.path("c")), decimal(price.path("d")), decimal(price.path("dp")),
                    decimal(price.path("pc"))));
        });
    }

    /** The IPOs of one status (upcoming, open, closed or listed), optionally only regular or sme issues. */
    public List<IpoListing> listIndiaIpos(String status, String issueType) {
        return cached("india:" + status + ":" + issueType,
                () -> upstoxIpoClient.fetchIpos(status, issueType, properties.getIndiaMaxPages()));
    }

    /** One India IPO; a listed one with a symbol also carries its latest NSE price. */
    public IndiaIpoDetail getIndiaIpoDetail(String id) {
        return cached("india-detail:" + id, () -> {
            IndiaIpoDetail detail = upstoxIpoClient.fetchIpo(id);
            IpoListing listing = detail.listing();
            if (!"listed".equals(listing.status()) || listing.symbol() == null) {
                return detail;
            }
            return new IndiaIpoDetail(listing, detail.lotSize(), detail.minimumQuantity(), detail.faceValue(),
                    detail.cutOffPrice(), detail.listingPrice(), detail.listingExchange(), detail.dailyStartTime(),
                    detail.dailyEndTime(), detail.rhpUrl(), detail.drhpUrl(), detail.timeline(), detail.registrar(),
                    detail.investors(), latestPrice(listing.symbol()));
        });
    }

    /** The price is an extra: when Upstox has none, or fails, the detail still opens without it. */
    private BigDecimal latestPrice(String symbol) {
        try {
            return upstoxMarketDataClient.fetchQuotes(List.of(symbol), "NSE").stream()
                    .findFirst().map(UpstoxMarketDataClient.UpstoxQuote::lastPrice).orElse(null);
        } catch (ResponseStatusException exception) {
            log.warn("No latest price for the listed IPO {}: {}", symbol, exception.getStatusCode());
            return null;
        }
    }

    /** Calls are serialized, and a value younger than the cache time is returned without a provider call. */
    @SuppressWarnings("unchecked")
    private synchronized <T> T cached(String key, Supplier<T> loader) {
        Object cached = cache.getIfPresent(key);
        if (cached != null) {
            return (T) cached;
        }
        T value = loader.get();
        cache.put(key, value);
        return value;
    }

    private static String text(JsonNode value) {
        return value.isTextual() && !value.asText().isBlank() ? value.asText().trim() : null;
    }

    private static BigDecimal decimal(JsonNode value) {
        return value.isNumber() ? value.decimalValue() : null;
    }

    private static LocalDate date(JsonNode value) {
        try {
            return value.isTextual() ? LocalDate.parse(value.asText()) : null;
        } catch (java.time.format.DateTimeParseException exception) {
            return null;
        }
    }
}
