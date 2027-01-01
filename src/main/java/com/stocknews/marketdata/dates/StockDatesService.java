package com.stocknews.marketdata.dates;

import com.stocknews.common.model.SectorMarket;
import com.stocknews.marketdata.BackgroundRefresher;
import com.stocknews.marketdata.BackgroundRefresher.Lane;
import com.stocknews.marketdata.dates.StockDate.Kind;
import com.stocknews.marketdata.dates.StockDatesDtos.StockDatesItem;
import com.stocknews.marketdata.dates.StockDatesDtos.StockDatesResponse;
import com.stocknews.marketdata.history.PriceHistory;
import com.stocknews.marketdata.history.PriceHistoryService;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * The coming results, dividends and other dates of stocks. Announced ones are saved and read again twice a day in the
 * background; the next dividend is worked out from the price history when none is announced.
 */
@Service
@Slf4j
public class StockDatesService {
    private static final Duration KEPT = Duration.ofHours(12);
    private static final Duration RETRY_AFTER = Duration.ofHours(1);
    private static final int DAYS_AHEAD = 120;
    /** NSE's two lists hold every company, so many symbols are served by one reading. */
    private static final int INDIA_BATCH = 100;
    private static final TypeReference<List<StockDate>> DATES = new TypeReference<>() {
    };

    private final FinnhubEarningsClient earningsClient;
    private final NseDatesClient nseClient;
    private final PriceHistoryService priceHistoryService;
    private final StockDatesRepository repository;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final BackgroundRefresher refresher;

    @Autowired
    public StockDatesService(FinnhubEarningsClient earningsClient, NseDatesClient nseClient,
                             PriceHistoryService priceHistoryService, StockDatesRepository repository, ObjectMapper objectMapper) {
        this(earningsClient, nseClient, priceHistoryService, repository, objectMapper,
                Executors.newSingleThreadScheduledExecutor(), Clock.systemUTC());
    }

    StockDatesService(FinnhubEarningsClient earningsClient, NseDatesClient nseClient, PriceHistoryService priceHistoryService,
                      StockDatesRepository repository, ObjectMapper objectMapper, ScheduledExecutorService executor, Clock clock) {
        this.earningsClient = earningsClient;
        this.nseClient = nseClient;
        this.priceHistoryService = priceHistoryService;
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.refresher = new BackgroundRefresher(List.of(
                new Lane(SectorMarket.INDIA.name(), INDIA_BATCH, RETRY_AFTER, () -> true, this::refreshIndia),
                new Lane(SectorMarket.US.name(), 1, RETRY_AFTER, () -> true, this::refreshUs)), executor, clock);
    }

    public StockDatesResponse getDates(SectorMarket market, List<String> requested) {
        List<String> symbols = PriceHistoryService.normalize(requested);
        List<String> ids = symbols.stream().map(symbol -> idOf(market, symbol)).toList();
        Map<String, StockDatesRow> saved = findSaved(ids);
        Instant oldest = clock.instant().minus(KEPT);
        refresher.request(Map.of(market.name(), ids.stream()
                .filter(id -> !saved.containsKey(id) || saved.get(id).getFetchedAt().isBefore(oldest)).toList()));
        Set<String> pending = new HashSet<>(refresher.pending(ids));
        // One that was saved between the first look and this one is no longer pending, so it is read again.
        Map<String, StockDatesRow> latest = saved.size() == ids.size() ? saved : findSaved(ids);
        PriceHistoryService.Found histories = priceHistoryService.find(market, symbols);
        List<StockDatesItem> rows = symbols.stream()
                .map(symbol -> toItem(symbol, latest.get(idOf(market, symbol)), histories.bySymbol().get(symbol))).toList();
        return new StockDatesResponse(rows, symbols.stream()
                .filter(symbol -> pending.contains(idOf(market, symbol)) || histories.pending().contains(symbol)).toList());
    }

    @PreDestroy
    void shutDown() {
        refresher.shutDown();
    }

    private StockDatesItem toItem(String symbol, StockDatesRow saved, PriceHistory history) {
        LocalDate today = LocalDate.now(clock);
        List<StockDate> dates = new ArrayList<>(saved == null ? List.of() : objectMapper.readValue(saved.getDates(), DATES));
        if (history != null && dates.stream().noneMatch(date -> date.kind() == Kind.EX_DIVIDEND && !date.date().isBefore(today))) {
            DividendForecast.next(history.dividends(), today)
                    .ifPresent(next -> dates.add(new StockDate(Kind.EX_DIVIDEND, next, null, true)));
        }
        LocalDate last = today.plusDays(DAYS_AHEAD);
        return new StockDatesItem(symbol, saved != null, dates.stream().distinct()
                .filter(date -> !date.date().isBefore(today) && !date.date().isAfter(last))
                .sorted(Comparator.comparing(StockDate::date)).toList());
    }

    private Map<String, List<String>> refreshUs(List<String> ids) {
        LocalDate today = LocalDate.now(clock);
        for (String id : ids) {
            try {
                save(id, earningsClient.fetch(symbolOf(id), today, today.plusDays(DAYS_AHEAD)));
            } catch (ResponseStatusException exception) {
                // The saved dates, if any, stay; the outbound call log has the status.
                log.warn("Stock dates not read: id={} reason={}", id, exception.getReason());
            }
        }
        return Map.of();
    }

    private Map<String, List<String>> refreshIndia(List<String> ids) {
        try {
            Map<String, List<StockDate>> announced = nseClient.fetchAll();
            ids.forEach(id -> save(id, announced.getOrDefault(symbolOf(id), List.of())));
        } catch (ResponseStatusException exception) {
            log.warn("Stock dates not read: market=INDIA symbols={} reason={}", ids.size(), exception.getReason());
        }
        return Map.of();
    }

    private void save(String id, List<StockDate> dates) {
        StockDatesRow row = repository.findById(id).orElseGet(StockDatesRow::new);
        row.setId(id);
        row.setDates(objectMapper.writeValueAsString(dates));
        row.setFetchedAt(clock.instant());
        row.touch(LocalDateTime.now(clock));
        repository.save(row);
    }

    private Map<String, StockDatesRow> findSaved(List<String> ids) {
        Map<String, StockDatesRow> rows = new HashMap<>();
        repository.findAllById(ids).forEach(row -> rows.put(row.getId(), row));
        return rows;
    }

    private static String idOf(SectorMarket market, String symbol) {
        return market + ":" + symbol;
    }

    private static String symbolOf(String id) {
        return id.substring(id.indexOf(':') + 1);
    }
}
