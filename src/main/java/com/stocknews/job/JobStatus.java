package com.stocknews.job;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/** One scheduled job for the admin page. */
public record JobStatus(
        @Schema(description = "The job's name, as used in the path of PUT /api/jobs/{job}") ScheduledJob job,
        @Schema(description = "The job's name in words") String title,
        @Schema(description = "When it runs by default, in words, with the time zone") String schedule,
        @Schema(description = "What the job does, which pages use its data and what happens when it fails") String description,
        @Schema(description = "Whether it runs at its times; off until an admin switches it on") boolean enabled,
        @Schema(description = "When it last ran by its schedule; null when it never did") Instant lastRunAt,
        @Schema(description = "Whether that scheduled run succeeded; null when it never ran") Boolean lastRunOk,
        @Schema(description = "When an admin last ran it by hand; null when nobody did") Instant lastManualRunAt,
        @Schema(description = "Whether that run by hand succeeded; null when nobody ran it") Boolean lastManualRunOk) {
    static JobStatus of(ScheduledJob job, JobSwitch saved) {
        return new JobStatus(job, job.title(), job.schedule(), job.description(), saved.isEnabled(), saved.getLastRunAt(),
                saved.getLastRunOk(), saved.getLastManualRunAt(), saved.getLastManualRunOk());
    }
}
