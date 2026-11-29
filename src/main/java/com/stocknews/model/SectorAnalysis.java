package com.stocknews.model;

import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** The latest analysis of one sector by one AI provider; a new one replaces it. Each market has its own table. */
@MappedSuperclass
@Getter
@Setter
public abstract class SectorAnalysis {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "analysis_id")
    private Integer id;

    @Column(name = "sector_id", nullable = false)
    private Integer sectorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 20)
    private AiProvider provider;

    @Column(name = "model", nullable = false, length = 100)
    private String model;

    /** The checked analysis as JSON (SectorAnalysisContent), including the data behind its charts and diagrams. */
    @Column(name = "content", nullable = false, columnDefinition = "text")
    private String content;

    @Column(name = "generated_at", nullable = false)
    private Instant generatedAt;
}
