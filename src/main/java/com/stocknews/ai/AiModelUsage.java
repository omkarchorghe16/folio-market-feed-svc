package com.stocknews.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/**
 * The requests sent to one model on the latest day it was asked, and what its provider last said about the daily limit. One row
 * per model: the first request of a new day starts the counts again, so the table does not grow.
 */
@Entity
@Table(name = "ai_model_usage", uniqueConstraints = @UniqueConstraint(columnNames = {"provider", "model"}))
@Getter
@NoArgsConstructor
public class AiModelUsage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The day the counts belong to, in {@link AiUsageService#QUOTA_ZONE}. */
    @Column(name = "usage_day", nullable = false)
    private LocalDate day;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 20)
    private AiProvider provider;

    @Column(name = "model", nullable = false, length = 100)
    private String model;

    @Column(name = "requests", nullable = false)
    private int requests;

    /** Requests answered with 429. */
    @Column(name = "refused", nullable = false)
    private int refused;

    /** Requests a day as the provider last reported it, kept from day to day; null while it never did. */
    @Column(name = "daily_limit")
    private Integer dailyLimit;

    /** Requests left as the provider last reported it; null when it did not. */
    @Column(name = "remaining")
    private Integer remaining;

    @Column(name = "last_request_at", nullable = false)
    private Instant lastRequestAt;

    public AiModelUsage(AiProvider provider, String model) {
        this.provider = provider;
        this.model = model;
    }

    void add(LocalDate today, boolean wasRefused, AiReportedLimit reported, Instant at) {
        if (!today.equals(day)) {
            day = today;
            requests = 0;
            refused = 0;
            remaining = null;
        }
        requests++;
        if (wasRefused) {
            refused++;
        }
        if (reported.dailyLimit() != null) {
            dailyLimit = reported.dailyLimit();
        }
        // An answer that says nothing makes an older "0 left" untrue; a refusal for another reason does not.
        if (reported.remaining() != null || !wasRefused) {
            remaining = reported.remaining();
        }
        lastRequestAt = at;
    }
}
