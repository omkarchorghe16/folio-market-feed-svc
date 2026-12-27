package com.stocknews.marketdata.us.alphavantage;

import com.stocknews.common.config.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class AlphaVantageOverviewService {
    /** Company figures change slowly, and the free plan allows only 25 calls a day. */
    static final Duration MAX_AGE = Duration.ofDays(30);
    private static final Duration PAUSE = Duration.ofHours(6);

    private final AlphaVantageOverviewClient alphaVantageOverviewClient;
    private final AlphaVantageOverviewRepository alphaVantageOverviewRepository;
    private final AlphaVantageApiCallRepository callRepository;
    private final AppProperties appProperties;

    private volatile Instant pausedUntil = Instant.EPOCH;

    /** False without a key, after a limit answer and once the day's calls (counted in PostgreSQL) are used up. */
    public boolean isAvailable() {
        String key = appProperties.getApis().getAlphaVantageKey();
        return key != null && !key.isBlank() && !Instant.now().isBefore(pausedUntil)
                && callRepository.countByCalledAtAfter(LocalDateTime.now().minusHours(24))
                < appProperties.getApis().getAlphaVantageDailyLimit();
    }

    /** Whether a saved overview (or null) is too old to use as the reserve. */
    public boolean needsFetch(AlphaVantageOverview saved) {
        return saved == null || saved.getUpdatedAt() == null
                || saved.getUpdatedAt().isBefore(LocalDateTime.now().minus(MAX_AGE));
    }

    /** Saves the overview of one company as the reserve of the combined US data. Does not throw for a failure. */
    public synchronized void refreshReserve(String symbol) {
        // The last call of the day may have been made while this one waited.
        if (!isAvailable()) {
            return;
        }
        AlphaVantageApiCall call = new AlphaVantageApiCall();
        call.setCalledAt(LocalDateTime.now());
        callRepository.saveAndFlush(call);
        try {
            refreshOverviews(List.of(symbol));
        } catch (ResponseStatusException exception) {
            int status = exception.getStatusCode().value();
            if (status == HttpStatus.TOO_MANY_REQUESTS.value() || status == HttpStatus.PAYMENT_REQUIRED.value()) {
                pausedUntil = Instant.now().plus(PAUSE);
                log.warn("Alpha Vantage paused until {}: {}", pausedUntil, exception.getReason());
            } else {
                log.warn("Alpha Vantage has no reserve data for {}: {}", symbol, exception.getReason());
            }
        }
    }

    @Transactional
    public List<AlphaVantageOverview> refreshOverviews(List<String> requestedSymbols) {
        List<String> symbols = requestedSymbols.stream()
                .map(symbol -> symbol.trim().toUpperCase(Locale.ROOT))
                .distinct()
                .toList();
        List<AlphaVantageOverview> overviews = alphaVantageOverviewClient.fetchOverviews(symbols);
        Map<String, AlphaVantageOverview> existing = new LinkedHashMap<>();
        alphaVantageOverviewRepository.findAllBySymbolIn(symbols)
                .forEach(overview -> existing.put(overview.getSymbol(), overview));
        for (AlphaVantageOverview overview : overviews) {
            AlphaVantageOverview stored = existing.get(overview.getSymbol());
            if (stored != null) {
                overview.setId(stored.getId());
            }
        }
        List<AlphaVantageOverview> saved = alphaVantageOverviewRepository.saveAllAndFlush(overviews);
        log.info("Saved {} Alpha Vantage overviews to PostgreSQL", saved.size());
        return saved;
    }
}
