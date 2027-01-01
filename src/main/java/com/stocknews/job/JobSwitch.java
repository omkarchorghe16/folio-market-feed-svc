package com.stocknews.job;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** Whether one scheduled job may run, and how its last runs went, by schedule and by hand. No row means off and never run. */
@Entity
@Table(name = "job_switch")
@Getter
@Setter
@NoArgsConstructor
public class JobSwitch {

    /** The name of a {@link ScheduledJob}. */
    @Id
    @Column(name = "job", length = 40)
    private String job;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "last_run_at")
    private Instant lastRunAt;

    @Column(name = "last_run_ok")
    private Boolean lastRunOk;

    @Column(name = "last_manual_run_at")
    private Instant lastManualRunAt;

    @Column(name = "last_manual_run_ok")
    private Boolean lastManualRunOk;

    public JobSwitch(String job) {
        this.job = job;
    }
}
