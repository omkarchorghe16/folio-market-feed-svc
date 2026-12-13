package com.stocknews.marketdata.us.finnhub;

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
import java.time.LocalDateTime;

/**
 * Finnhub price of one US symbol, with company details and ratios when they were asked for. {@code updatedDate}
 * is when the price was fetched, {@code detailsUpdatedDate} when the details were.
 */
@Entity
@Table(name = "finnhub_market_data",
        uniqueConstraints = @UniqueConstraint(name = "uk_finnhub_market_data_symbol", columnNames = "symbol"))
@Getter
@Setter
@NoArgsConstructor
public class FinnhubMarketData extends AuditedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 20)
    private String symbol;

    @Column(precision = 20, scale = 4)
    private BigDecimal price;

    @Column(name = "price_change", precision = 20, scale = 4)
    private BigDecimal change;

    @Column(name = "change_percentage", precision = 20, scale = 4)
    private BigDecimal changePercentage;

    @Column(name = "open_price", precision = 20, scale = 4)
    private BigDecimal open;

    @Column(name = "day_high", precision = 20, scale = 4)
    private BigDecimal dayHigh;

    @Column(name = "day_low", precision = 20, scale = 4)
    private BigDecimal dayLow;

    @Column(name = "previous_close", precision = 20, scale = 4)
    private BigDecimal previousClose;

    /** Exchange time of the price, in seconds since 1970. */
    @Column(name = "quote_time")
    private Long quoteTime;

    @Column(name = "company_name", length = 255)
    private String companyName;

    @Column(length = 120)
    private String exchange;

    @Column(length = 120)
    private String industry;

    /** The company's reporting currency, when details were fetched. */
    @Column(length = 10)
    private String currency;

    @Column(length = 255)
    private String website;

    /** In US dollars (Finnhub reports millions). */
    @Column(name = "market_cap", precision = 24, scale = 2)
    private BigDecimal marketCap;

    @Column(name = "pe_ratio", precision = 20, scale = 4)
    private BigDecimal peRatio;

    @Column(precision = 20, scale = 4)
    private BigDecimal eps;

    @Column(precision = 20, scale = 4)
    private BigDecimal beta;

    @Column(name = "week_52_high", precision = 20, scale = 4)
    private BigDecimal week52High;

    @Column(name = "week_52_low", precision = 20, scale = 4)
    private BigDecimal week52Low;

    @Column(name = "details_updated_date")
    private LocalDateTime detailsUpdatedDate;
}
