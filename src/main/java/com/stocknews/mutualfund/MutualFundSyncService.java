package com.stocknews.mutualfund;

import com.stocknews.common.exception.SyncRejectedException;
import com.stocknews.marketdata.india.groww.GrowwProperties;
import com.stocknews.mutualfund.MfSyncRun.Status;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Copies the provider's mutual fund catalog into the mf_* tables, one call at a time with a pause between calls. First
 * the whole list (every fund, with its fund house and category), then, for a run with details, each fund's page data
 * and its Regular plan, skipping funds fetched within mutual-funds.detail-refresh-days unless forced. A 429 is never
 * retried: the run stops, and no run may start until the pause is over, so the app never calls the provider again
 * while it is limited. What was saved before the stop is kept.
 */
@Service
@Slf4j
public class MutualFundSyncService {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMM HH:mm 'IST'")
            .withZone(ZoneId.of("Asia/Kolkata"));
    private static final int SAVE_PROGRESS_EVERY = 25;

    private final MutualFundSource source;
    private final MutualFundStore store;
    private final MfFundRepository fundRepository;
    private final MfSyncRunRepository runRepository;
    private final MutualFundCatalogService catalogService;
    private final MutualFundProperties properties;
    private final GrowwProperties growwProperties;
    private final ExecutorService executor;
    private final Clock clock;
    private final AtomicBoolean running = new AtomicBoolean();

    @Autowired
    public MutualFundSyncService(MutualFundSource source, MutualFundStore store, MfFundRepository fundRepository,
            MfSyncRunRepository runRepository, MutualFundCatalogService catalogService,
            MutualFundProperties properties, GrowwProperties growwProperties) {
        this(source, store, fundRepository, runRepository, catalogService, properties, growwProperties,
                Executors.newSingleThreadExecutor(task -> {
                    Thread thread = new Thread(task, "mutual-fund-sync");
                    thread.setDaemon(true);
                    return thread;
                }), Clock.systemUTC());
    }

    MutualFundSyncService(MutualFundSource source, MutualFundStore store, MfFundRepository fundRepository,
            MfSyncRunRepository runRepository, MutualFundCatalogService catalogService,
            MutualFundProperties properties, GrowwProperties growwProperties, ExecutorService executor, Clock clock) {
        this.source = source;
        this.store = store;
        this.fundRepository = fundRepository;
        this.runRepository = runRepository;
        this.catalogService = catalogService;
        this.properties = properties;
        this.growwProperties = growwProperties;
        this.executor = executor;
        this.clock = clock;
    }

    /**
     * Starts a run in the background and returns at once.
     *
     * @param withDetails false to read only the list (prices, sizes, short returns)
     * @param force       fetch every fund's details, however recent
     * @throws SyncRejectedException 409 while a run is going, 429 while the provider's limit pause lasts
     */
    public MutualFundSyncStatus start(boolean withDetails, boolean force) {
        return start(withDetails, force, () -> { });
    }

    /** The same, and runs {@code onFailure} when the run, which goes on in the background, does not reach its end. */
    public synchronized MutualFundSyncStatus start(boolean withDetails, boolean force, Runnable onFailure) {
        if (running.get()) {
            throw new SyncRejectedException(HttpStatus.CONFLICT, "A mutual fund sync is already running.");
        }
        Optional<Instant> pause = activePause();
        if (pause.isPresent()) {
            throw new SyncRejectedException(HttpStatus.TOO_MANY_REQUESTS, pauseMessage(pause.get()));
        }
        MfSyncRun run = new MfSyncRun();
        run.setStatus(Status.RUNNING);
        run.setWithDetails(withDetails);
        run.setForced(force);
        run.setStartedAt(clock.instant());
        MfSyncRun saved = runRepository.save(run);
        running.set(true);
        executor.execute(() -> {
            execute(saved);
            if (saved.getStatus() != Status.DONE) {
                onFailure.run();
            }
        });
        return status();
    }

    /**
     * For the scheduler: starts a run unless one is going or the provider's pause lasts, which is only logged.
     *
     * @param onFailure called when the run, which goes on in the background, does not reach its end
     */
    public void startScheduled(boolean withDetails, Runnable onFailure) {
        try {
            start(withDetails, false, onFailure);
        } catch (SyncRejectedException refusal) {
            log.info("Scheduled mutual fund sync skipped: reason={}", refusal.getMessage());
        }
    }

    public MutualFundSyncStatus status() {
        Optional<MfSyncRun> last = runRepository.findFirstByOrderByStartedAtDesc();
        Optional<Instant> pause = activePause();
        String message = pause.map(this::pauseMessage)
                .orElseGet(() -> last.map(MfSyncRun::getMessage).orElse("The catalog has not been synced yet."));
        long fundCount = fundRepository.count();
        int detailed = (int) fundRepository.countByListedTrueAndDetailSyncedAtIsNotNull();
        return new MutualFundSyncStatus(running.get(), pause.orElse(null), message, (int) fundCount, detailed,
                last.map(MutualFundSyncService::toRun).orElse(null));
    }

    /** True when no fund has been saved yet. */
    public boolean isCatalogEmpty() {
        return fundRepository.count() == 0;
    }

    /** A run cut short by a restart is marked, so it is not shown as running. */
    public void markInterruptedRuns() {
        for (MfSyncRun run : runRepository.findByStatus(Status.RUNNING)) {
            run.setStatus(Status.INTERRUPTED);
            run.setFinishedAt(clock.instant());
            run.setMessage("The sync was cut short when the service stopped. Funds saved before that are kept.");
            runRepository.save(run);
        }
    }

    // ---- The run ----

    private void execute(MfSyncRun run) {
        try {
            Set<String> listed = syncList(run);
            if (run.isWithDetails()) {
                syncDetails(run);
            }
            finish(run, Status.DONE, null, "Synced " + run.getFundsListed() + " funds"
                    + (run.isWithDetails() ? "; details fetched for " + run.getDetailsFetched() + ", skipped "
                    + run.getDetailsSkipped() + " (recent), failed " + run.getDetailsFailed() : "") + ".");
            log.info("Mutual fund sync done: listed={} detailsFetched={} skipped={} failed={}", listed.size(),
                    run.getDetailsFetched(), run.getDetailsSkipped(), run.getDetailsFailed());
        } catch (MutualFundSourceException exception) {
            if (exception.isRateLimited()) {
                Duration wait = exception.getRetryAfter().orElse(Duration.ofMinutes(properties.getLimitPauseMinutes()));
                Instant until = clock.instant().plus(wait);
                finish(run, Status.RATE_LIMITED, until, source.name() + " answered 429 Too Many Requests, so the sync "
                        + "stopped. No sync can start until " + TIME.format(until) + ". Data saved so far is kept.");
                log.warn("Mutual fund sync stopped by a rate limit: source={} pausedSeconds={}", source.name(),
                        wait.toSeconds());
            } else {
                finish(run, Status.FAILED, null, "The sync stopped: " + exception.getMessage()
                        + ". Data saved so far is kept.");
                log.warn("Mutual fund sync failed: reason={}", exception.getMessage());
            }
        } catch (RuntimeException exception) {
            finish(run, Status.FAILED, null, "The sync stopped because of an internal error. Data saved so far is kept.");
            log.error("Mutual fund sync failed: exceptionType={}", exception.getClass().getSimpleName(), exception);
        } finally {
            running.set(false);
            catalogService.clearCache();
        }
    }

    private Set<String> syncList(MfSyncRun run) {
        Set<String> listed = new HashSet<>();
        int size = growwProperties.getPageSize();
        int total = Integer.MAX_VALUE;
        for (int page = 0; page * size < total; page++) {
            MutualFundListPage result = source.fetchListPage(page, size);
            waitBetweenCalls();
            total = result.totalResults();
            if (result.funds().isEmpty()) {
                break;
            }
            listed.addAll(store.saveListing(result.funds(), clock.instant()));
            run.setFundsListed(listed.size());
            runRepository.save(run);
        }
        // Only a list read to its end shows which funds are gone.
        if (!listed.isEmpty() && listed.size() >= total) {
            int unlisted = store.markUnlisted(listed);
            if (unlisted > 0) {
                log.info("Mutual funds no longer listed: count={}", unlisted);
            }
        }
        return listed;
    }

    private void syncDetails(MfSyncRun run) {
        List<Integer> all = fundRepository.findListedIds();
        List<Integer> due = run.isForced() ? all : fundRepository.findIdsNeedingDetails(
                clock.instant().minus(Duration.ofDays(properties.getDetailRefreshDays())));
        run.setDetailsSkipped(all.size() - due.size());
        for (int index = 0; index < due.size(); index++) {
            Integer fundId = due.get(index);
            Optional<MfFund> fund = store.findFund(fundId);
            if (fund.isEmpty()) {
                continue;
            }
            try {
                syncFund(fundId, fund.get());
                run.setDetailsFetched(run.getDetailsFetched() + 1);
            } catch (MutualFundSourceException exception) {
                if (exception.isRateLimited()) {
                    runRepository.save(run);
                    throw exception;
                }
                run.setDetailsFailed(run.getDetailsFailed() + 1);
                log.warn("Mutual fund detail failed: schemeCode={} reason={}", fund.get().getSchemeCode(),
                        exception.getMessage());
            } catch (RuntimeException exception) {
                run.setDetailsFailed(run.getDetailsFailed() + 1);
                log.warn("Mutual fund detail could not be saved: schemeCode={} exceptionType={}",
                        fund.get().getSchemeCode(), exception.getClass().getSimpleName());
            }
            if ((index + 1) % SAVE_PROGRESS_EVERY == 0) {
                runRepository.save(run);
            }
        }
    }

    /**
     * The Direct plan's page, then the Regular plan's when the fund has one. The Regular plan is extra: when only it fails,
     * the fund still counts as fetched (a 429 still stops the run).
     */
    private void syncFund(Integer fundId, MfFund fund) {
        Optional<MutualFundDetail> direct = source.fetchDetail(fund.getSlug());
        waitBetweenCalls();
        if (direct.isEmpty()) {
            throw new MutualFundSourceException(source.name() + " has no page for this fund", null);
        }
        store.saveDirectDetail(fundId, direct.get(), source.name(), clock.instant());
        String regularSlug = direct.get().regularSlug();
        if (regularSlug == null || regularSlug.equals(direct.get().slug())) {
            return;
        }
        try {
            Optional<MutualFundDetail> regular = source.fetchDetail(regularSlug);
            // An old id can lead back to this fund's own page (a merged scheme): that is not another plan.
            regular.filter(plan -> !fund.getSchemeCode().equals(plan.schemeCode()))
                    .ifPresent(plan -> store.savePlanDetail(fundId, plan, source.name(), clock.instant()));
        } catch (MutualFundSourceException exception) {
            if (exception.isRateLimited()) {
                throw exception;
            }
            log.info("Mutual fund Regular plan skipped: schemeCode={} reason={}", fund.getSchemeCode(),
                    exception.getMessage());
        } finally {
            waitBetweenCalls();
        }
    }

    private void finish(MfSyncRun run, Status status, Instant pausedUntil, String message) {
        run.setStatus(status);
        run.setPausedUntil(pausedUntil);
        run.setFinishedAt(clock.instant());
        run.setMessage(message);
        runRepository.save(run);
    }

    // ---- Limits ----

    /** The end of the provider's pause, when the latest limited run's pause has not ended. */
    private Optional<Instant> activePause() {
        Instant now = clock.instant();
        return runRepository.findFirstByStatusOrderByStartedAtDesc(Status.RATE_LIMITED)
                .map(MfSyncRun::getPausedUntil)
                .filter(until -> until.isAfter(now));
    }

    private String pauseMessage(Instant until) {
        return source.name() + " answered 429 Too Many Requests, so mutual fund syncs are paused until "
                + TIME.format(until) + ". Starting one earlier would only be refused; data saved so far is shown.";
    }

    private void waitBetweenCalls() {
        long millis = growwProperties.getRequestIntervalMillis();
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("The mutual fund sync was interrupted", exception);
        }
    }

    private static MutualFundSyncStatus.Run toRun(MfSyncRun run) {
        return new MutualFundSyncStatus.Run(run.getId(), run.getStatus().name(), run.isWithDetails(), run.isForced(),
                run.getStartedAt(), run.getFinishedAt(), run.getFundsListed(), run.getDetailsFetched(),
                run.getDetailsSkipped(), run.getDetailsFailed());
    }

    @PreDestroy
    void shutDown() {
        executor.shutdownNow();
    }
}
