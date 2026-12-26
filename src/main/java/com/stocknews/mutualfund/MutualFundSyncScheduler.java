package com.stocknews.mutualfund;

import com.stocknews.job.JobSwitchService;
import com.stocknews.job.ScheduledJob;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The mutual fund catalog: the list daily (prices, sizes, short returns; about 18 calls) and every fund's details weekly
 * (about two calls a fund). Both run only while an administrator has switched them on, and are skipped while the provider's 429 pause lasts. Configure with
 * mutual-funds.schedule.*; at startup a full sync runs once when the catalog is empty.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class MutualFundSyncScheduler {
    private final MutualFundSyncService syncService;
    private final MutualFundProperties properties;
    private final JobSwitchService jobs;

    @Scheduled(cron = "${mutual-funds.schedule.list-cron:0 30 6 * * *}",
            zone = "${mutual-funds.schedule.timezone:Asia/Kolkata}")
    public void runDailyListSync() {
        jobs.runIfEnabled(ScheduledJob.MUTUAL_FUND_LIST, () -> syncService.startScheduled(false,
                () -> jobs.failedLater(ScheduledJob.MUTUAL_FUND_LIST)));
    }

    @Scheduled(cron = "${mutual-funds.schedule.details-cron:0 0 2 * * SUN}",
            zone = "${mutual-funds.schedule.timezone:Asia/Kolkata}")
    public void runWeeklyDetailSync() {
        jobs.runIfEnabled(ScheduledJob.MUTUAL_FUND_DETAILS, () -> syncService.startScheduled(true,
                () -> jobs.failedLater(ScheduledJob.MUTUAL_FUND_DETAILS)));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        syncService.markInterruptedRuns();
        if (properties.isSyncOnStartup() && syncService.isCatalogEmpty()) {
            log.info("Mutual fund catalog is empty; starting a full sync");
            syncService.startScheduled(true, () -> jobs.failedLater(ScheduledJob.MUTUAL_FUND_DETAILS));
        }
    }
}
