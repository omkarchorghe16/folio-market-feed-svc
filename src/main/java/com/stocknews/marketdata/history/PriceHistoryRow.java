package com.stocknews.marketdata.history;

import com.stocknews.common.model.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** The last history read for one symbol of one market. */
@Entity
@Table(name = "price_histories")
@Getter
@Setter
@NoArgsConstructor
public class PriceHistoryRow extends AuditedEntity {
    /** Market and symbol, such as INDIA:TCS. */
    @Id
    @Column(length = 40)
    private String id;

    /** The {@link PriceHistory} as JSON. */
    @Column(nullable = false, columnDefinition = "text")
    private String history;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;
}
