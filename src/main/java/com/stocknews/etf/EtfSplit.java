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

/** The AI's newest estimate of how one ETF is spread over company sizes and sectors. The same for every user. */
@Entity
@Table(name = "etf_splits", uniqueConstraints = @UniqueConstraint(columnNames = {"market", "symbol"}))
@Getter
@Setter
public class EtfSplit extends SavedAnalysis {

    @Enumerated(EnumType.STRING)
    @Column(name = "market", nullable = false, length = 10)
    private SectorMarket market;

    @Column(name = "symbol", nullable = false, length = 30)
    private String symbol;
}
