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
 * The latest analysis of one ETF by one AI provider, found by market and upper-case ticker. Named etf_fund_analyses
 * so it stays apart from folio-portfolio-api's etf_* tables, which keep the ETFs themselves.
 */
@Entity
@Table(name = "etf_fund_analyses",
        uniqueConstraints = @UniqueConstraint(columnNames = {"market", "symbol", "provider"}))
@Getter
@Setter
public class EtfAnalysis extends SavedAnalysis {

    @Enumerated(EnumType.STRING)
    @Column(name = "market", nullable = false, length = 10)
    private SectorMarket market;

    @Column(name = "symbol", nullable = false, length = 30)
    private String symbol;

    /** The ETF's name as the user keeps it, for reading the table. */
    @Column(name = "etf_name", length = 150)
    private String etfName;
}
