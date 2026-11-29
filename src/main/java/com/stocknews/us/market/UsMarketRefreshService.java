package com.stocknews.us.market;

import com.stocknews.model.FinnhubMarketData;
import com.stocknews.service.FmpProfileService;
import com.stocknews.us.finnhub.FinnhubMarketDataService;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Refreshes US market data in the background, one provider call after another: Finnhub prices first, then Finnhub
 * ratios, then FMP profiles. A symbol is not tried again for {@link #RETRY_AFTER}, so one without data is not asked
 * for over and over. The queues are in memory; the app asks again after a restart.
 */
@Service
@Slf4j
public class UsMarketRefreshService {
    static final Duration RETRY_AFTER = Duration.ofMinutes(15);
    private static final long PAUSED_WAIT_SECONDS = 30;

    private final FinnhubMarketDataService finnhubService;
    private final FmpProfileService fmpProfileService;
    private final ScheduledExecutorService executor;
    private final Clock clock;

    private final Set<String> prices = new LinkedHashSet<>();
    private final Set<String> ratios = new LinkedHashSet<>();
    private final Set<String> profiles = new LinkedHashSet<>();
    private final Set<String> inProgress = new LinkedHashSet<>();
    private final Map<String, Instant> attempted = new HashMap<>();
    private boolean running;

    @Autowired
    public UsMarketRefreshService(FinnhubMarketDataService finnhubService, FmpProfileService fmpProfileService) {
        this(finnhubService, fmpProfileService, Executors.newSingleThreadScheduledExecutor(), Clock.systemUTC());
    }

    UsMarketRefreshService(FinnhubMarketDataService finnhubService, FmpProfileService fmpProfileService,
                           ScheduledExecutorService executor, Clock clock) {
        this.finnhubService = finnhubService;
        this.fmpProfileService = fmpProfileService;
        this.executor = executor;
        this.clock = clock;
    }

    /** Queues what is stale. Returns at once. */
    public void request(Collection<String> stalePrices, Collection<String> staleRatios,
                        Collection<String> staleProfiles) {
        synchronized (this) {
            enqueue(prices, "price", stalePrices);
            enqueue(ratios, "ratios", staleRatios);
            enqueue(profiles, "profile", staleProfiles);
            if (running || isIdle()) {
                return;
            }
            running = true;
        }
        executor.execute(this::drain);
    }

    /** Which of the symbols are still waiting or being refreshed. */
    public synchronized List<String> pending(Collection<String> symbols) {
        return symbols.stream()
                .filter(symbol -> prices.contains(symbol) || ratios.contains(symbol)
                        || profiles.contains(symbol) || inProgress.contains(symbol))
                .toList();
    }

    @PreDestroy
    void shutDown() {
        executor.shutdownNow();
    }

    private void enqueue(Set<String> queue, String kind, Collection<String> symbols) {
        Instant retryBefore = clock.instant().minus(RETRY_AFTER);
        for (String symbol : symbols) {
            Instant last = attempted.get(kind + ":" + symbol);
            if (last == null || last.isBefore(retryBefore)) {
                queue.add(symbol);
            }
        }
    }

    private boolean isIdle() {
        return prices.isEmpty() && ratios.isEmpty() && profiles.isEmpty();
    }

    private void drain() {
        while (true) {
            Task task;
            synchronized (this) {
                if (isIdle()) {
                    running = false;
                    return;
                }
                task = nextTask();
                if (task == null) {
                    // Only Finnhub work is left and Finnhub is paused after a limit: wait without calling it.
                    executor.schedule(this::drain, PAUSED_WAIT_SECONDS, TimeUnit.SECONDS);
                    return;
                }
                inProgress.addAll(task.symbols());
            }
            run(task);
        }
    }

    /** Takes the next work off its queue; null when it has to wait. Called while holding the lock. */
    private Task nextTask() {
        if (!finnhubService.isPaused()) {
            if (!prices.isEmpty()) {
                return new Task("price", List.of(takeFirst(prices)));
            }
            if (!ratios.isEmpty()) {
                return new Task("ratios", List.of(takeFirst(ratios)));
            }
        }
        if (profiles.isEmpty()) {
            return null;
        }
        List<String> batch = List.copyOf(profiles);
        profiles.clear();
        return new Task("profile", batch);
    }

    private static String takeFirst(Set<String> queue) {
        String first = queue.iterator().next();
        queue.remove(first);
        return first;
    }

    private void run(Task task) {
        boolean needsProfile = false;
        try {
            if ("profile".equals(task.kind())) {
                fmpProfileService.getProfiles(task.symbols());
            } else {
                String symbol = task.symbols().getFirst();
                boolean withRatios = "ratios".equals(task.kind());
                // Without a Finnhub price, FMP is the only other source.
                needsProfile = finnhubService.getMarketData(symbol, withRatios)
                        .map(FinnhubMarketData::getPrice)
                        .isEmpty();
            }
        } catch (RuntimeException exception) {
            log.error("US market refresh failed: kind={} symbols={} exceptionType={}",
                    task.kind(), task.symbols().size(), exception.getClass().getSimpleName());
        } finally {
            synchronized (this) {
                task.symbols().forEach(symbol -> attempted.put(task.kind() + ":" + symbol, clock.instant()));
                if (needsProfile) {
                    enqueue(profiles, "profile", task.symbols());
                }
                inProgress.removeAll(task.symbols());
            }
        }
    }

    private record Task(String kind, List<String> symbols) {
    }
}
