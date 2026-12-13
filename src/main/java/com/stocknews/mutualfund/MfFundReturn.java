package com.stocknews.mutualfund;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Returns (percent, annualised beyond one year) and risk ratios of a fund's Direct plan, one row per fund. The list
 * sync fills return1d, return1y and return3y; the detail sync fills the rest.
 */
@Entity
@Table(name = "mf_fund_returns")
@Getter
@Setter
public class MfFundReturn {
    @Id
    @Column(name = "fund_id")
    private Integer fundId;

    @Column(name = "return_1d", precision = 10, scale = 4) private BigDecimal return1d;
    @Column(name = "return_1w", precision = 10, scale = 4) private BigDecimal return1w;
    @Column(name = "return_1m", precision = 10, scale = 4) private BigDecimal return1m;
    @Column(name = "return_3m", precision = 10, scale = 4) private BigDecimal return3m;
    @Column(name = "return_6m", precision = 10, scale = 4) private BigDecimal return6m;
    @Column(name = "return_1y", precision = 10, scale = 4) private BigDecimal return1y;
    @Column(name = "return_3y", precision = 10, scale = 4) private BigDecimal return3y;
    @Column(name = "return_5y", precision = 10, scale = 4) private BigDecimal return5y;
    @Column(name = "return_10y", precision = 10, scale = 4) private BigDecimal return10y;
    @Column(name = "return_since_launch", precision = 10, scale = 4) private BigDecimal sinceLaunch;
    @Column(name = "category_return_1y", precision = 10, scale = 4) private BigDecimal categoryReturn1y;
    @Column(name = "category_return_3y", precision = 10, scale = 4) private BigDecimal categoryReturn3y;
    @Column(name = "category_return_5y", precision = 10, scale = 4) private BigDecimal categoryReturn5y;
    @Column(name = "sharpe_ratio", precision = 10, scale = 4) private BigDecimal sharpeRatio;
    @Column(name = "sortino_ratio", precision = 10, scale = 4) private BigDecimal sortinoRatio;
    @Column(name = "alpha", precision = 10, scale = 4) private BigDecimal alpha;
    @Column(name = "beta", precision = 10, scale = 4) private BigDecimal beta;
    @Column(name = "standard_deviation", precision = 10, scale = 4) private BigDecimal standardDeviation;
    @Column(name = "rank_1y") private Integer rank1y;
    @Column(name = "rank_3y") private Integer rank3y;
    @Column(name = "rank_5y") private Integer rank5y;
    @Column(name = "rank_count_1y") private Integer rankCount1y;
    @Column(name = "rank_count_3y") private Integer rankCount3y;
    @Column(name = "rank_count_5y") private Integer rankCount5y;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
