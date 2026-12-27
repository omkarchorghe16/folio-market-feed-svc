package com.stocknews.marketdata.india.nse;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The last trading day of one NSE stock or ETF, from NSE's daily files: closing price, day's range, volume, 52-week
 * range and, for a company, P/E and market cap. The reserve of the India market data; amounts are in rupees.
 */
@Entity
@Table(name = "nse_daily_stats")
@Getter
@Setter
@NoArgsConstructor
public class NseDailyStats {
    @Id
    @Column(length = 40)
    private String symbol;

    /** The day the prices belong to; older than the other rows' day for a stock that did not trade since. */
    @Column(name = "trade_date", nullable = false)
    private LocalDate tradeDate;

    @Column(name = "close_price", precision = 20, scale = 4)
    private BigDecimal close;

    @Column(name = "previous_close", precision = 20, scale = 4)
    private BigDecimal previousClose;

    @Column(name = "open_price", precision = 20, scale = 4)
    private BigDecimal open;

    @Column(name = "day_high", precision = 20, scale = 4)
    private BigDecimal dayHigh;

    @Column(name = "day_low", precision = 20, scale = 4)
    private BigDecimal dayLow;

    private Long volume;

    /** Empty for ETFs and for companies that make a loss. */
    @Column(name = "pe_ratio", precision = 20, scale = 4)
    private BigDecimal peRatio;

    /** Empty for ETFs. */
    @Column(name = "market_cap", precision = 30, scale = 2)
    private BigDecimal marketCap;

    /** Adjusted for bonus issues, splits and rights. */
    @Column(name = "week_52_high", precision = 20, scale = 4)
    private BigDecimal week52High;

    @Column(name = "week_52_low", precision = 20, scale = 4)
    private BigDecimal week52Low;
}
