package com.stocknews.marketdata.us.twelvedata;

import com.stocknews.common.config.AppProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Saves Twelve Data quotes, the reserve for US prices, volume and 52-week ranges. The free plan allows 8 symbols a minute
 * and 800 a day: calls are a minute apart, and after a limit answer none is made until the limit is over. Nothing here
 * throws for a Twelve Data failure.
 */
@Service
@Slf4j
public class TwelveDataQuoteService {
    /** Symbols of one call, which is all the free plan allows in a minute. */
    public static final int BATCH = 8;
    static final Duration MAX_AGE = Duration.ofHours(6);
    private static final Duration BETWEEN_CALLS = Duration.ofSeconds(61);
    private static final Duration REFUSED_KEY_PAUSE = Duration.ofHours(6);

    private final TwelveDataQuoteClient client;
    private final TwelveDataQuoteRepository repository;
    private final AppProperties appProperties;
    private final Clock clock;

    private volatile Instant nextCallAt = Instant.EPOCH;
    private volatile Instant pausedUntil = Instant.EPOCH;

    @Autowired
    public TwelveDataQuoteService(TwelveDataQuoteClient client, TwelveDataQuoteRepository repository,
                                  AppProperties appProperties) {
        this(client, repository, appProperties, Clock.systemDefaultZone());
    }

    TwelveDataQuoteService(TwelveDataQuoteClient client, TwelveDataQuoteRepository repository,
                           AppProperties appProperties, Clock clock) {
        this.client = client;
        this.repository = repository;
        this.appProperties = appProperties;
        this.clock = clock;
    }

    /** False without a key, and while paused after the daily limit or a refused key. */
    public boolean isAvailable() {
        String key = appProperties.getApis().getTwelveDataKey();
        return key != null && !key.isBlank() && !clock.instant().isBefore(pausedUntil);
    }

    /** Whether the minute since the last call is over. */
    public boolean isReadyForNextCall() {
        return !clock.instant().isBefore(nextCallAt);
    }

    /** Whether a saved quote (or null) is too old to use as the reserve. */
    public boolean needsFetch(TwelveDataQuote saved) {
        return saved == null || saved.getUpdatedDate() == null
                || saved.getUpdatedDate().isBefore(LocalDateTime.now(clock).minus(MAX_AGE));
    }

    /** Fetches and saves up to {@link #BATCH} symbols in one call. */
    public synchronized void refresh(List<String> symbols) {
        // The call before this one may have reached the limit.
        if (symbols.isEmpty() || !isAvailable()) {
            return;
        }
        nextCallAt = clock.instant().plus(BETWEEN_CALLS);
        try {
            List<TwelveDataQuote> quotes = client.fetchQuotes(symbols.stream().limit(BATCH).toList());
            LocalDateTime now = LocalDateTime.now(clock);
            quotes.forEach(quote -> quote.touch(now));
            repository.saveAll(quotes);
            log.info("Saved {} of {} Twelve Data quotes", quotes.size(), symbols.size());
        } catch (TwelveDataLimitException exception) {
            if (exception.isDaily()) {
                // The credits come back at midnight UTC.
                pausedUntil = clock.instant().atOffset(ZoneOffset.UTC).truncatedTo(ChronoUnit.DAYS).plusDays(1)
                        .toInstant();
            }
            log.warn("{}; next call after {}", exception.getMessage(),
                    exception.isDaily() ? pausedUntil : nextCallAt);
        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode().isSameCodeAs(HttpStatus.SERVICE_UNAVAILABLE)) {
                pausedUntil = clock.instant().plus(REFUSED_KEY_PAUSE);
            }
            log.warn("Twelve Data quotes not saved: {}", exception.getReason());
        }
    }
}
