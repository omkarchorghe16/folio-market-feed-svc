package com.stocknews.job;

import java.time.Instant;

/** One scheduled job for the admin page. lastRunAt and lastRunOk are null until it ran by its schedule. */
public record JobStatus(ScheduledJob job, String title, String schedule, String description, boolean enabled, Instant lastRunAt,
        Boolean lastRunOk) {
    static JobStatus of(ScheduledJob job, JobSwitch saved) {
        return new JobStatus(job, job.title(), job.schedule(), job.description(), saved.isEnabled(), saved.getLastRunAt(),
                saved.getLastRunOk());
    }
}
