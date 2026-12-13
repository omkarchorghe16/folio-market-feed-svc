package com.stocknews.etf;

import com.stocknews.ai.SavedAnalysis;
import com.stocknews.common.model.SectorMarket;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * The latest analysis of one ETF type by one AI provider. typeKey is the type's name in lower case with single
 * spaces; the type names of a market are unique ignoring case.
 */
@Entity
@Table(name = "etf_type_analyses",
        uniqueConstraints = @UniqueConstraint(columnNames = {"market", "type_key", "provider"}))
@Getter
@Setter
public class EtfTypeAnalysis extends SavedAnalysis {

    @Enumerated(EnumType.STRING)
    @Column(name = "market", nullable = false, length = 10)
    private SectorMarket market;

    @Column(name = "type_key", nullable = false, length = 120)
    private String typeKey;

    /** The name as the user wrote it, for reading the table. */
    @Column(name = "type_name", nullable = false, length = 120)
    private String typeName;
}
