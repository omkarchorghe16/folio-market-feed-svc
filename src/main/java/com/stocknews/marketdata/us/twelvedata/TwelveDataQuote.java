package com.stocknews.marketdata.us.twelvedata;

import com.stocknews.common.model.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** The last quote of one US stock or ETF from Twelve Data, the reserve for prices, volume and the 52-week range. */
@Entity
@Table(name = "twelve_data_quotes")
@Getter
@Setter
@NoArgsConstructor
public class TwelveDataQuote extends AuditedEntity {
    @Id
    @Column(length = 20)
    private String symbol;

    @Column(length = 255)
    private String name;

    @Column(length = 60)
    private String exchange;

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

    private Long volume;

    @Column(name = "week_52_high", precision = 20, scale = 4)
    private BigDecimal week52High;

    @Column(name = "week_52_low", precision = 20, scale = 4)
    private BigDecimal week52Low;
}
