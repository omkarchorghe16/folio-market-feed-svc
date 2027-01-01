package com.stocknews.marketdata.history;

import com.stocknews.common.model.SectorMarket;
import com.stocknews.marketdata.BackgroundRefresher;
import com.stocknews.marketdata.BackgroundRefresher.Lane;
import com.stocknews.marketdata.history.PriceHistory.WeekClose;
import com.stocknews.marketdata.history.PriceHistoryDtos.PriceHistoryItem;
import com.stocknews.marketdata.history.PriceHistoryDtos.PriceHistoryResponse;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/** Price histories: saved ones at once, missing and old ones read one at a time in the background. */
@Service
@Slf4j
public class PriceHistoryService {
    /** Stands for the main index of the market. */
    public static final String INDEX = "INDEX";
    private static final String HISTORY = "price-history";
    private static final Duration KEPT = Duration.ofHours(20);
    private static final Duration RETRY_AFTER = Duration.ofHours(1);
    private static final PriceHistory NOTHING = new PriceHistory(List.of(), List.of());

    private final YahooChartClient client;
    private final PriceHistoryRepository repository;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final BackgroundRefresher refresher;

    /** pending: the symbols still being read; a symbol without data is in neither part. */
    public record Found(Map<String, PriceHistory> bySymbol, Set<String> pending) {
    }

    @Autowired
    public PriceHistoryService(YahooChartClient client, PriceHistoryRepository repository, ObjectMapper objectMapper) {
        this(client, repository, objectMapper, Executors.newSingleThreadScheduledExecutor(), Clock.systemUTC());
    }

    PriceHistoryService(YahooChartClient client, PriceHistoryRepository repository, ObjectMapper objectMapper,
                        ScheduledExecutorService executor, Clock clock) {
        this.client = client;
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.refresher = new BackgroundRefresher(
                List.of(new Lane(HISTORY, 1, RETRY_AFTER, () -> true, this::refresh)), executor, clock);
    }

    public PriceHistoryResponse getHistories(SectorMarket market, List<String> requested) {
        List<String> symbols = normalize(requested);
        Found found = find(market, symbols);
        return new PriceHistoryResponse(symbols.stream()
                .map(symbol -> new PriceHistoryItem(symbol, closesOf(found.bySymbol().get(symbol)))).toList(),
                symbols.stream().filter(found.pending()::contains).toList());
    }

    /** What is saved for the symbols (upper case); missing and old ones are asked for in the background. */
    public Found find(SectorMarket market, List<String> symbols) {
        List<String> ids = symbols.stream().map(symbol -> market + ":" + symbol).toList();
        Instant oldest = clock.instant().minus(KEPT);
        Map<String, PriceHistoryRow> saved = findSaved(ids);
        refresher.request(Map.of(HISTORY, ids.stream()
                .filter(id -> !saved.containsKey(id) || saved.get(id).getFetchedAt().isBefore(oldest)).toList()));
        Set<String> pending = new HashSet<>();
        refresher.pending(ids).forEach(id -> pending.add(symbolOf(id)));
        // One that was saved between the first look and this one is no longer pending, so it is read again.
        Map<String, PriceHistory> bySymbol = new HashMap<>();
        (saved.size() == ids.size() ? saved : findSaved(ids)).forEach((id, row) ->
                bySymbol.put(symbolOf(id), objectMapper.readValue(row.getHistory(), PriceHistory.class)));
        return new Found(bySymbol, pending);
    }

    public static List<String> normalize(List<String> symbols) {
        return symbols.stream().map(symbol -> symbol.trim().toUpperCase(Locale.ROOT)).distinct().toList();
    }

    @PreDestroy
    void shutDown() {
        refresher.shutDown();
    }

    private Map<String, PriceHistoryRow> findSaved(List<String> ids) {
        Map<String, PriceHistoryRow> rows = new HashMap<>();
        repository.findAllById(ids).forEach(row -> rows.put(row.getId(), row));
        return rows;
    }

    private Map<String, List<String>> refresh(List<String> ids) {
        for (String id : ids) {
            try {
                SectorMarket market = SectorMarket.valueOf(id.substring(0, id.indexOf(':')));
                save(id, client.fetch(market, symbolOf(id)).orElse(NOTHING));
            } catch (ResponseStatusException exception) {
                // The saved history, if any, stays; the outbound call log has the status.
                log.warn("Price history not read: id={} reason={}", id, exception.getReason());
            }
        }
        return Map.of();
    }

    private void save(String id, PriceHistory history) {
        PriceHistoryRow row = repository.findById(id).orElseGet(PriceHistoryRow::new);
        row.setId(id);
        row.setHistory(objectMapper.writeValueAsString(history));
        row.setFetchedAt(clock.instant());
        row.touch(LocalDateTime.now(clock));
        repository.save(row);
    }

    private static String symbolOf(String id) {
        return id.substring(id.indexOf(':') + 1);
    }

    private static List<WeekClose> closesOf(PriceHistory history) {
        return history == null ? List.of() : history.closes();
    }
}
