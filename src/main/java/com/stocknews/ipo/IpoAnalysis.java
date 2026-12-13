package com.stocknews.ipo;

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

/** The latest analysis of one IPO by one AI provider. ipoKey is the id the IPO list gives the IPO. */
@Entity
@Table(name = "ipo_analyses", uniqueConstraints = @UniqueConstraint(columnNames = {"market", "ipo_key", "provider"}))
@Getter
@Setter
public class IpoAnalysis extends SavedAnalysis {

    @Enumerated(EnumType.STRING)
    @Column(name = "market", nullable = false, length = 10)
    private SectorMarket market;

    @Column(name = "ipo_key", nullable = false, length = 150)
    private String ipoKey;
}
