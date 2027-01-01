package com.stocknews.marketdata.dates;

import com.stocknews.common.model.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** The announced dates last read for one symbol of one market. */
@Entity
@Table(name = "stock_dates")
@Getter
@Setter
@NoArgsConstructor
public class StockDatesRow extends AuditedEntity {
    /** Market and symbol, such as INDIA:TCS. */
    @Id
    @Column(length = 40)
    private String id;

    /** The list of {@link StockDate} as JSON. */
    @Column(nullable = false, columnDefinition = "text")
    private String dates;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;
}
