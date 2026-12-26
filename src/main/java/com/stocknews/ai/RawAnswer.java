package com.stocknews.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * What a provider really returned for one saved analysis, so an administrator can compare it with what the page shows.
 * One row per kind, subject and provider: a new analysis replaces it, like the analysis itself.
 */
@Entity
@Table(name = "ai_raw_answers", indexes = @Index(name = "ai_raw_answers_written", columnList = "kind, generated_at"))
@Getter
@Setter
@NoArgsConstructor
public class RawAnswer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "raw_answer_id")
    private Integer id;

    @Column(name = "kind", nullable = false, length = 20)
    private String kind;

    @Column(name = "subject", nullable = false, length = 1000)
    private String subject;

    /** Kept as text, so a new provider needs no change to a database check. */
    @Column(name = "provider", nullable = false, length = 20)
    private String provider;

    /** The same instant as the analysis's generatedAt; that is how a page finds its answer. */
    @Column(name = "generated_at", nullable = false)
    private Instant generatedAt;

    /** The parts as JSON: part, model and the provider's text, unchanged. */
    @Column(name = "parts", nullable = false, columnDefinition = "text")
    private String parts;
}
