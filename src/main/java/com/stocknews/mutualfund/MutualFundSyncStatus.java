package com.stocknews.mutualfund;

import java.time.Instant;

/**
 * Whether the mutual fund sync is running or paused, and how the latest run went.
 *
 * @param pausedUntil when set, the provider answered 429 and no sync may start before this time
 * @param message     a sentence for the user about the latest run (or the pause)
 */
public record MutualFundSyncStatus(boolean running, Instant pausedUntil, String message, int fundCount,
        int fundsWithDetails, Run lastRun) {

    /** status is RUNNING, DONE, RATE_LIMITED, FAILED or INTERRUPTED. */
    public record Run(Integer id, String status, boolean withDetails, boolean forced, Instant startedAt,
            Instant finishedAt, int fundsListed, int detailsFetched, int detailsSkipped, int detailsFailed) {
    }
}
