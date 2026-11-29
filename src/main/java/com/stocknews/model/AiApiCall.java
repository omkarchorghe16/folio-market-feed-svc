package com.stocknews.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** One request sent to an AI provider; the daily limit is counted from these rows, so a restart keeps it. */
@Entity
@Table(name = "ai_api_calls")
@Getter
@NoArgsConstructor
public class AiApiCall {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 20)
    private AiProvider provider;

    @Column(name = "called_at", nullable = false)
    private Instant calledAt;

    public AiApiCall(AiProvider provider, Instant calledAt) {
        this.provider = provider;
        this.calledAt = calledAt;
    }
}
