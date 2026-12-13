package com.stocknews.mutualfund;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * One plan of a fund (Direct or Regular, Growth), with the values that differ between plans. Regular plans cost more
 * because of the distributor's commission; Groww offers only Direct plans for investment.
 */
@Entity
@Table(name = "mf_fund_plans")
@Getter
@Setter
public class MfFundPlan {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "plan_id")
    private Integer id;

    @Column(name = "fund_id", nullable = false)
    private Integer fundId;

    @Column(name = "scheme_code", nullable = false, unique = true, length = 20)
    private String schemeCode;

    @Column(name = "slug", nullable = false, length = 200)
    private String slug;

    @Column(name = "plan_type", length = 20) private String planType;
    @Column(name = "scheme_type", length = 20) private String schemeType;
    @Column(name = "isin", length = 20) private String isin;
    @Column(name = "nav", precision = 18, scale = 4) private BigDecimal nav;
    @Column(name = "nav_date") private LocalDate navDate;
    @Column(name = "expense_ratio", precision = 8, scale = 4) private BigDecimal expenseRatio;
    @Column(name = "return_1y", precision = 10, scale = 4) private BigDecimal return1y;
    @Column(name = "return_3y", precision = 10, scale = 4) private BigDecimal return3y;
    @Column(name = "return_5y", precision = 10, scale = 4) private BigDecimal return5y;
    @Column(name = "return_since_launch", precision = 10, scale = 4) private BigDecimal sinceLaunch;

    @Column(name = "available_for_investment", nullable = false)
    private boolean availableForInvestment;

    @Column(name = "synced_at", nullable = false)
    private Instant syncedAt;
}
