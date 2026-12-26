package com.stocknews.job;

import com.stocknews.common.logging.ExceptionLog;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * The switches of the scheduled jobs, and the one way a scheduler starts its job: {@link #runIfEnabled} does nothing while the
 * job is off. The "Run now" buttons and the first download at startup do not pass here, so they work either way. The metric
 * folio.job.runs feeds the JobFailed alert.
 */
@Service
@Slf4j
public class JobSwitchService {
    private static final String RUNS = "folio.job.runs";

    private final JobSwitchRepository repository;
    private final MeterRegistry meters;

    public JobSwitchService(JobSwitchRepository repository, MeterRegistry meters) {
        this.repository = repository;
        this.meters = meters;
        // Counted from zero, so Prometheus sees the first failure as an increase.
        for (ScheduledJob job : ScheduledJob.values()) {
            meters.counter(RUNS, "job", job.name(), "outcome", "failed");
        }
    }

    public List<JobStatus> list() {
        return Arrays.stream(ScheduledJob.values()).map(job -> JobStatus.of(job, find(job))).toList();
    }

    public void setEnabled(ScheduledJob job, boolean enabled) {
        JobSwitch saved = find(job);
        saved.setEnabled(enabled);
        repository.save(saved);
        log.info("Scheduled job switched: job={} enabled={}", job, enabled);
    }

    /** Runs the work when the job is on. A failure is logged and counted, never thrown. */
    public void runIfEnabled(ScheduledJob job, Runnable work) {
        if (!find(job).isEnabled()) {
            log.debug("Scheduled job is off: job={}", job);
            return;
        }
        log.info("Scheduled job started: job={}", job);
        boolean ok = false;
        try {
            work.run();
            ok = true;
        } catch (RuntimeException exception) {
            log.error("Scheduled job failed: job={}\n{}", job, ExceptionLog.stackTrace(exception));
        }
        finished(job, ok);
    }

    /** For a job that goes on in the background after {@link #runIfEnabled} returned, and then fails. */
    public void failedLater(ScheduledJob job) {
        finished(job, false);
    }

    private void finished(ScheduledJob job, boolean ok) {
        meters.counter(RUNS, "job", job.name(), "outcome", ok ? "ok" : "failed").increment();
        // Read again: the switch may have been changed while the job ran.
        JobSwitch saved = find(job);
        saved.setLastRunAt(Instant.now());
        saved.setLastRunOk(ok);
        repository.save(saved);
    }

    private JobSwitch find(ScheduledJob job) {
        return repository.findById(job.name()).orElseGet(() -> new JobSwitch(job.name()));
    }
}
