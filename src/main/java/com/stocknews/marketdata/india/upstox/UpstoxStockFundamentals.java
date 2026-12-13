package com.stocknews.marketdata.india.upstox;

import com.stocknews.common.model.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** Company profile and key ratios of one NSE stock from Upstox. Upserted on refresh. */
@Entity
@Table(name = "upstox_stock_fundamentals",
        uniqueConstraints = @UniqueConstraint(name = "uk_upstox_fundamentals_symbol", columnNames = "symbol"))
@Getter
@Setter
@NoArgsConstructor
public class UpstoxStockFundamentals extends AuditedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String symbol;

    @Column(nullable = false, length = 20)
    private String isin;

    @Column(length = 120)
    private String sector;

    @Column(name = "company_profile", columnDefinition = "TEXT")
    private String companyProfile;

    @Column(name = "pe_ratio", precision = 20, scale = 4)
    private BigDecimal peRatio;

    @Column(name = "price_to_book", precision = 20, scale = 4)
    private BigDecimal priceToBook;

    /** Percentages, e.g. 8.69 for 8.69%. */
    @Column(precision = 20, scale = 4)
    private BigDecimal roe;

    @Column(precision = 20, scale = 4)
    private BigDecimal roa;

    @Column(precision = 20, scale = 4)
    private BigDecimal roce;

    @Column(name = "ev_to_ebitda", precision = 20, scale = 4)
    private BigDecimal evToEbitda;

    @Column(name = "quick_ratio", precision = 20, scale = 4)
    private BigDecimal quickRatio;
}
