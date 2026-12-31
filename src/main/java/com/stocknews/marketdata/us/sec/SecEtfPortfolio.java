package com.stocknews.marketdata.us.sec;

import com.stocknews.common.model.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/** The last portfolio read for one US ETF. */
@Entity
@Table(name = "sec_etf_portfolios")
@Getter
@Setter
@NoArgsConstructor
public class SecEtfPortfolio extends AuditedEntity {
    @Id
    @Column(length = 20)
    private String symbol;

    /** The day the holdings are of; null for a fund that files no portfolio. */
    @Column(name = "report_date")
    private LocalDate reportDate;

    /** The list of {@link FundPortfolio.Company} as JSON. */
    @Column(nullable = false, columnDefinition = "text")
    private String companies;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;
}
