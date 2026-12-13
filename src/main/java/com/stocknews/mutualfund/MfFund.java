package com.stocknews.mutualfund;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * One mutual fund, as its Direct Growth plan (the plan Groww lists). Other plans of the same fund are in mf_fund_plans.
 * Amounts are in crores of rupees, returns and ratios in percent.
 */
@Entity
@Table(name = "mf_funds")
@Getter
@Setter
public class MfFund {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "fund_id")
    private Integer id;

    /** AMFI's scheme code of the Direct plan, such as 122639. */
    @Column(name = "scheme_code", nullable = false, unique = true, length = 20)
    private String schemeCode;

    /** The provider's page id, such as parag-parikh-long-term-value-fund-direct-growth. */
    @Column(name = "slug", nullable = false, length = 200)
    private String slug;

    @Column(name = "regular_slug", length = 200)
    private String regularSlug;

    @Column(name = "scheme_name", nullable = false, length = 250)
    private String schemeName;

    @Column(name = "fund_name", length = 250)
    private String fundName;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "amc_id", nullable = false)
    private MfAmc amc;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private MfCategory category;

    @Column(name = "plan_type", length = 20)
    private String planType;

    @Column(name = "scheme_type", length = 20)
    private String schemeType;

    @Column(name = "isin", length = 20)
    private String isin;

    @Column(name = "nav", precision = 18, scale = 4)
    private BigDecimal nav;

    @Column(name = "nav_date")
    private LocalDate navDate;

    @Column(name = "aum_crore", precision = 18, scale = 2)
    private BigDecimal aumCrore;

    @Column(name = "expense_ratio", precision = 8, scale = 4)
    private BigDecimal expenseRatio;

    @Column(name = "base_expense_ratio", precision = 8, scale = 4)
    private BigDecimal baseExpenseRatio;

    @Column(name = "portfolio_turnover", precision = 10, scale = 2)
    private BigDecimal portfolioTurnover;

    @Column(name = "benchmark", length = 200)
    private String benchmark;

    @Column(name = "benchmark_name", length = 250)
    private String benchmarkName;

    /** Low, Moderately Low, Moderate, Moderately High, High or Very High (SEBI's riskometer). */
    @Column(name = "risk", length = 40)
    private String risk;

    /** The riskometer as 1 (low) to 6 (very high). */
    @Column(name = "risk_rating")
    private Integer riskRating;

    /** The provider's own rating, 1 to 5. */
    @Column(name = "rating")
    private Integer rating;

    @Column(name = "launch_date")
    private LocalDate launchDate;

    @Column(name = "exit_load", length = 1000)
    private String exitLoad;

    @Column(name = "min_lumpsum", precision = 14, scale = 2)
    private BigDecimal minLumpsum;

    @Column(name = "min_sip", precision = 14, scale = 2)
    private BigDecimal minSip;

    @Column(name = "lock_in", length = 60)
    private String lockIn;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "fund_manager_names", length = 500)
    private String fundManagerNames;

    @Column(name = "logo_url", length = 300)
    private String logoUrl;

    @Column(name = "available_for_investment", nullable = false)
    private boolean availableForInvestment;

    @Column(name = "closed", nullable = false)
    private boolean closed;

    /** False once the provider's list no longer has the fund; the row is kept. */
    @Column(name = "listed", nullable = false)
    private boolean listed;

    @Column(name = "list_synced_at")
    private Instant listSyncedAt;

    /** When the full details were last saved; null until the first detail fetch. */
    @Column(name = "detail_synced_at")
    private Instant detailSyncedAt;
}
