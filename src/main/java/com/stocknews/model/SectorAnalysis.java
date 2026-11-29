package com.stocknews.model;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.Setter;

/** A saved analysis of one sector. Each market has its own table. */
@MappedSuperclass
@Getter
@Setter
public abstract class SectorAnalysis extends SavedAnalysis {

    @Column(name = "sector_id", nullable = false)
    private Integer sectorId;
}
