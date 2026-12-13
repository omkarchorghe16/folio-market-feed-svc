package com.stocknews.marketdata;

import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * Refreshes symbols on one background thread, a few at a time. Each {@link Lane} is one kind of work; earlier lanes
 * go first, and the symbols asked for last go to the front of their lane, so what is being viewed fills first. A
 * symbol is not tried again in a lane before the lane's retry time, so one without data is not asked for over and
 * over. The queues are in memory; the app asks again after a restart.
 */
@Slf4j
public class BackgroundRefresher {
    private static final long UNAVAILABLE_WAIT_SECONDS = 30;

    /**
     * One kind of work.
     *
     * @param available false while the provider must not be called; the lane's symbols then wait
     * @param work      refreshes a batch and returns the symbols to queue in another lane, by lane name
     */
    public record Lane(String name, int batchSize, Duration retryAfter, BooleanSupplier available,
                       Function<List<String>, Map<String, List<String>>> work) {
    }

    private record Task(Lane lane, List<String> symbols) {
    }

    private final List<Lane> lanes;
    private final ScheduledExecutorService executor;
    private final Clock clock;
    private final Map<String, Set<String>> queues = new HashMap<>();
    private final Set<String> inProgress = new LinkedHashSet<>();
    private final Map<String, Instant> attempted = new HashMap<>();
    private boolean running;

    public BackgroundRefresher(List<Lane> lanes, ScheduledExecutorService executor, Clock clock) {
        this.lanes = List.copyOf(lanes);
        this.executor = executor;
        this.clock = clock;
        this.lanes.forEach(lane -> queues.put(lane.name(), new LinkedHashSet<>()));
    }

    /** Queues the symbols of each named lane ahead of anything already waiting. Returns at once. */
    public void request(Map<String, ? extends Collection<String>> symbolsByLane) {
        synchronized (this) {
            lanes.forEach(lane -> {
                Collection<String> symbols = symbolsByLane.get(lane.name());
                if (symbols != null) {
                    enqueue(lane, symbols);
                }
            });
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
                .filter(symbol -> inProgress.contains(symbol)
                        || queues.values().stream().anyMatch(queue -> queue.contains(symbol)))
                .toList();
    }

    public void shutDown() {
        executor.shutdownNow();
    }

    private void enqueue(Lane lane, Collection<String> symbols) {
        Set<String> queue = queues.get(lane.name());
        Instant retryBefore = clock.instant().minus(lane.retryAfter());
        Set<String> reordered = new LinkedHashSet<>();
        for (String symbol : symbols) {
            Instant last = attempted.get(lane.name() + ":" + symbol);
            if (queue.contains(symbol) || last == null || last.isBefore(retryBefore)) {
                reordered.add(symbol);
            }
        }
        reordered.addAll(queue);
        queue.clear();
        queue.addAll(reordered);
    }

    private boolean isIdle() {
        return queues.values().stream().allMatch(Set::isEmpty);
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
                    // The only work left is for providers that must not be called now.
                    executor.schedule(this::drain, UNAVAILABLE_WAIT_SECONDS, TimeUnit.SECONDS);
                    return;
                }
                inProgress.addAll(task.symbols());
            }
            run(task);
        }
    }

    /** Takes the next batch off the first lane that has work and is available. Called while holding the lock. */
    private Task nextTask() {
        for (Lane lane : lanes) {
            Set<String> queue = queues.get(lane.name());
            if (!queue.isEmpty() && lane.available().getAsBoolean()) {
                List<String> batch = queue.stream().limit(lane.batchSize()).toList();
                batch.forEach(queue::remove);
                return new Task(lane, batch);
            }
        }
        return null;
    }

    private void run(Task task) {
        Map<String, List<String>> followUps = Map.of();
        try {
            followUps = task.lane().work().apply(task.symbols());
        } catch (RuntimeException exception) {
            log.error("Market data refresh failed: lane={} symbols={} exceptionType={}", task.lane().name(),
                    task.symbols().size(), exception.getClass().getSimpleName());
        } finally {
            synchronized (this) {
                task.symbols().forEach(symbol ->
                        attempted.put(task.lane().name() + ":" + symbol, clock.instant()));
                Map<String, List<String>> next = followUps;
                lanes.forEach(lane -> {
                    List<String> symbols = next.get(lane.name());
                    if (symbols != null) {
                        enqueue(lane, symbols);
                    }
                });
                inProgress.removeAll(task.symbols());
            }
        }
    }
}
