package com.stocknews.mutualfund;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One holding of a fund in its latest disclosed portfolio. A detail sync replaces all of a fund's holdings; sector and
 * asset allocation are added up from these rows when read.
 */
@Entity
@Table(name = "mf_holdings", indexes = @Index(name = "ix_mf_holdings_fund", columnList = "fund_id"))
@Getter
@Setter
public class MfHolding {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "holding_id")
    private Integer id;

    @Column(name = "fund_id", nullable = false)
    private Integer fundId;

    @Column(name = "company_name", nullable = false, length = 250)
    private String companyName;

    @Column(name = "sector_name", length = 120) private String sectorName;
    /** Equity, Debenture, Treasury Bills, Mutual Fund… */
    @Column(name = "instrument_name", length = 120) private String instrumentName;
    /** EQUITY, DEBT, CASH or OTHERS: the asset class. */
    @Column(name = "nature_name", length = 60) private String natureName;
    @Column(name = "rating", length = 60) private String rating;
    @Column(name = "market_value_crore", precision = 18, scale = 4) private BigDecimal marketValueCrore;
    @Column(name = "weight_percent", precision = 10, scale = 4) private BigDecimal weightPercent;
    @Column(name = "portfolio_date") private LocalDate portfolioDate;
}
