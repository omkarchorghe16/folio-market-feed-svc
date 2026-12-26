package com.stocknews.digest;

import com.stocknews.job.JobSwitchService;
import com.stocknews.job.ScheduledJob;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Scheduled task for running the daily digest.
 * Runs only while an administrator has switched it on (Admin > Scheduled jobs).
 * Cron expression is configurable via app.schedule.cron-expression (default: weekdays 9 AM America/Chicago).
 */
@Component
@RequiredArgsConstructor
public class DigestScheduler {
    private final DigestService digestService;
    private final JobSwitchService jobs;

    /**
     * Scheduled job that runs the daily digest.
     * Default: 9:00 AM on weekdays (Mon-Fri) in America/Chicago timezone.
     * Configure via: app.schedule.cron-expression
     */
    @Scheduled(cron = "${app.schedule.cron-expression:0 0 9 * * MON-FRI}", zone = "${app.schedule.timezone:America/Chicago}")
    public void sendScheduledDigest() {
        jobs.runIfEnabled(ScheduledJob.DIGEST, digestService::sendDailyDigest);
    }
}
