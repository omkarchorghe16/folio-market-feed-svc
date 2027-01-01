package com.stocknews.job;

import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// A database of its own: the shared one loses its tables when another test's context closes.
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:job_switch;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
class JobSwitchTest {
    @Autowired
    private JobSwitchService service;

    @Autowired
    private JobSwitchRepository repository;

    @Autowired
    private MeterRegistry meters;

    @AfterEach
    void clean() {
        repository.deleteAll();
    }

    @Test
    void everyJobIsOffUntilSwitchedOn() {
        AtomicInteger runs = new AtomicInteger();
        assertThat(service.list()).hasSize(ScheduledJob.values().length).noneMatch(JobStatus::enabled);
        service.runIfEnabled(ScheduledJob.DIGEST, runs::incrementAndGet);
        assertThat(runs).hasValue(0);

        service.setEnabled(ScheduledJob.DIGEST, true);
        service.runIfEnabled(ScheduledJob.DIGEST, runs::incrementAndGet);
        service.runIfEnabled(ScheduledJob.US_SYMBOLS, runs::incrementAndGet);
        assertThat(runs).hasValue(1);
        assertThat(service.list().get(0)).satisfies(job -> {
            assertThat(job.enabled()).isTrue();
            assertThat(job.lastRunOk()).isTrue();
            assertThat(job.lastRunAt()).isNotNull();
        });
    }

    @Test
    void aFailureIsNotedAndCountedAndDoesNotStopTheScheduler() {
        service.setEnabled(ScheduledJob.US_SYMBOLS, true);
        var failed = meters.counter("folio.job.runs", "job", "US_SYMBOLS", "outcome", "failed");
        double before = failed.count();
        service.runIfEnabled(ScheduledJob.US_SYMBOLS, () -> {
            throw new IllegalStateException("provider away");
        });
        assertThat(failed.count()).isEqualTo(before + 1);
        assertThat(service.list().get(1).lastRunOk()).isFalse();

        service.failedLater(ScheduledJob.US_SYMBOLS);
        assertThat(failed.count()).isEqualTo(before + 2);
    }

    @Test
    void aRunByHandIsSavedBesideTheScheduledOneAndWorksWhileTheJobIsOff() {
        assertThat(service.runByHand(ScheduledJob.INDIA_SYMBOLS, () -> "done")).isEqualTo("done");
        assertThat(service.list().get(2)).satisfies(job -> {
            assertThat(job.enabled()).isFalse();
            assertThat(job.lastManualRunAt()).isNotNull();
            assertThat(job.lastManualRunOk()).isTrue();
            assertThat(job.lastRunAt()).isNull();
        });

        assertThatThrownBy(() -> service.runByHand(ScheduledJob.INDIA_SYMBOLS, () -> {
            throw new IllegalStateException("provider away");
        })).hasMessage("provider away");
        assertThat(service.list().get(2).lastManualRunOk()).isFalse();
    }
}
