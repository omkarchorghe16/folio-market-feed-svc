package com.stocknews.mutualfund;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** One run of the mutual fund sync, for the status shown in the app and in the logs. */
@Entity
@Table(name = "mf_sync_runs")
@Getter
@Setter
public class MfSyncRun {
    public enum Status {
        RUNNING,
        DONE,
        /** The provider answered 429; nothing is called until pausedUntil. */
        RATE_LIMITED,
        FAILED,
        /** The service stopped while it ran. */
        INTERRUPTED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "run_id")
    private Integer id;

    /** True when every fund's details were fetched again, however recent. */
    @Column(name = "forced", nullable = false)
    private boolean forced;

    /** False for a list-only run (prices, sizes and short returns). */
    @Column(name = "with_details", nullable = false)
    private boolean withDetails;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status;

    @Column(name = "started_at", nullable = false) private Instant startedAt;
    @Column(name = "finished_at") private Instant finishedAt;
    @Column(name = "paused_until") private Instant pausedUntil;
    @Column(name = "funds_listed", nullable = false) private int fundsListed;
    @Column(name = "details_fetched", nullable = false) private int detailsFetched;
    @Column(name = "details_skipped", nullable = false) private int detailsSkipped;
    @Column(name = "details_failed", nullable = false) private int detailsFailed;
    @Column(name = "message", length = 1000) private String message;
}
