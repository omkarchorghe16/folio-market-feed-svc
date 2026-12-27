package com.stocknews.marketdata.india.nse;

import com.stocknews.marketdata.india.nse.NseDailyFileParser.Row;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Saves NSE's daily files to {@code nse_daily_stats}: one download a day covers every NSE stock and ETF, so there is no
 * quota to run out of. Nothing here throws for an NSE failure; the saved rows stay.
 */
@Service
@Slf4j
public class NseDailyStatsService {
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    /** NSE publishes a day's files in the evening. */
    private static final LocalTime PUBLISHED = LocalTime.of(19, 0);
    /** After a try, whether or not it found something new. */
    static final Duration RETRY_AFTER = Duration.ofHours(1);
    /** More than the longest run of market holidays with its weekends. */
    private static final int MAX_DAYS_BACK = 7;

    private final NseDailyFileClient client;
    private final NseDailyStatsRepository repository;
    private final Clock clock;

    private volatile Instant nextTry = Instant.EPOCH;

    @Autowired
    public NseDailyStatsService(NseDailyFileClient client, NseDailyStatsRepository repository) {
        this(client, repository, Clock.systemUTC());
    }

    NseDailyStatsService(NseDailyFileClient client, NseDailyStatsRepository repository, Clock clock) {
        this.client = client;
        this.repository = repository;
        this.clock = clock;
    }

    /** Whether NSE should have files of a later trading day than the saved ones, and it is time to look. */
    public boolean needsRefresh() {
        return !clock.instant().isBefore(nextTry)
                && repository.findLatestTradeDate().map(saved -> saved.isBefore(expectedTradeDate())).orElse(true);
    }

    /** Downloads and saves the newest trading day when it is not saved yet. */
    public synchronized void refresh() {
        // Another batch of symbols may have done this while this one waited.
        if (!needsRefresh()) {
            return;
        }
        nextTry = clock.instant().plus(RETRY_AFTER);
        try {
            Optional<Map<String, Row>> prices = newestPrices();
            if (prices.isEmpty()) {
                log.info("NSE has no daily files of a later trading day yet");
                return;
            }
            save(prices.get());
        } catch (IOException | IllegalArgumentException exception) {
            log.warn("NSE daily files not saved, keeping the saved ones: {}", exception.getMessage());
        }
    }

    private Optional<Map<String, Row>> newestPrices() throws IOException {
        Optional<LocalDate> saved = repository.findLatestTradeDate();
        LocalDate day = expectedTradeDate();
        for (int back = 0; back < MAX_DAYS_BACK && saved.map(day::isAfter).orElse(true); back++) {
            Optional<String> csv = client.fetch(NseDailyFile.PRICES, day);
            if (csv.isPresent()) {
                Map<String, Row> rows = NseDailyFileParser.parse(csv.get(), NseDailyFile.PRICES, "DATE1", "CLOSEPRICE");
                // For a holiday NSE answers with the file of the trading day before it.
                return Optional.of(rows).filter(found -> saved.map(tradeDate(found)::isAfter).orElse(true));
            }
            day = weekday(day.minusDays(1));
        }
        return Optional.empty();
    }

    private void save(Map<String, Row> prices) {
        LocalDate day = tradeDate(prices);
        Map<String, Row> ratios = optional(NseDailyFile.PE, day, "SYMBOLPE");
        Map<String, Row> ranges = optional(NseDailyFile.WEEK_52, day, "ADJUSTED52WEEKHIGH", "ADJUSTED52WEEKLOW");
        Map<String, Row> marketCaps = optional(NseDailyFile.MARKET_CAP, day, "MARKETCAPRS");

        Map<String, NseDailyStats> stats = new HashMap<>(repository.findAll().stream()
                .collect(Collectors.toMap(NseDailyStats::getSymbol, Function.identity())));
        prices.forEach((symbol, row) -> {
            NseDailyStats target = stats.computeIfAbsent(symbol, NseDailyStatsService::newStats);
            target.setTradeDate(Objects.requireNonNullElse(row.date("DATE1"), day));
            target.setClose(row.positive("CLOSEPRICE"));
            target.setPreviousClose(row.positive("PREVCLOSE"));
            target.setOpen(row.positive("OPENPRICE"));
            target.setDayHigh(row.positive("HIGHPRICE"));
            target.setDayLow(row.positive("LOWPRICE"));
            BigDecimal volume = row.positive("TTLTRDQNTY");
            target.setVolume(volume == null ? null : volume.longValue());
        });
        // When one of these files is missing, its values stay as they were saved before.
        stats.forEach((symbol, target) -> {
            if (!ratios.isEmpty()) {
                Row row = ratios.get(symbol);
                BigDecimal ratio = row == null ? null : row.positive("SYMBOLPE");
                target.setPeRatio(ratio != null || row == null ? ratio : row.positive("ADJUSTEDPE"));
            }
            if (ranges.containsKey(symbol)) {
                target.setWeek52High(ranges.get(symbol).positive("ADJUSTED52WEEKHIGH"));
                target.setWeek52Low(ranges.get(symbol).positive("ADJUSTED52WEEKLOW"));
            }
            if (marketCaps.containsKey(symbol)) {
                target.setMarketCap(marketCaps.get(symbol).positive("MARKETCAPRS"));
            }
        });
        repository.saveAll(stats.values());
        log.info("Saved NSE daily files of {}: {} traded, {} with P/E, {} with 52-week range, {} with market cap",
                day, prices.size(), ratios.size(), ranges.size(), marketCaps.size());
    }

    /** Empty when the file is missing or not readable; the prices are still worth saving. */
    private Map<String, Row> optional(NseDailyFile file, LocalDate day, String... neededColumns) {
        try {
            Optional<String> csv = client.fetch(file, day);
            if (csv.isPresent()) {
                return NseDailyFileParser.parse(csv.get(), file, neededColumns);
            }
            log.warn("NSE has no {} file for {}", file, day);
        } catch (IOException | IllegalArgumentException exception) {
            log.warn("NSE {} file of {} left out: {}", file, day, exception.getMessage());
        }
        return Map.of();
    }

    private static NseDailyStats newStats(String symbol) {
        NseDailyStats stats = new NseDailyStats();
        stats.setSymbol(symbol);
        return stats;
    }

    /** @throws IllegalArgumentException when no row has a readable date */
    private static LocalDate tradeDate(Map<String, Row> prices) {
        return prices.values().stream().map(row -> row.date("DATE1")).filter(Objects::nonNull)
                .max(LocalDate::compareTo)
                .orElseThrow(() -> new IllegalArgumentException("The NSE daily prices have no date"));
    }

    private LocalDate expectedTradeDate() {
        ZonedDateTime now = clock.instant().atZone(INDIA);
        return weekday(now.toLocalTime().isBefore(PUBLISHED) ? now.toLocalDate().minusDays(1) : now.toLocalDate());
    }

    /** The day itself, or the Friday before a weekend. */
    private static LocalDate weekday(LocalDate day) {
        return switch (day.getDayOfWeek()) {
            case SATURDAY -> day.minusDays(1);
            case SUNDAY -> day.minusDays(2);
            default -> day;
        };
    }
}
