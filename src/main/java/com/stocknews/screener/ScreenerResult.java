package com.stocknews.screener;

import com.stocknews.ai.SavedAnalysis;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * The latest screen of one set of filters by one AI provider. screenKey is the market and the chosen filters in a fixed
 * lower-case form, so the same choices find the same row.
 */
@Entity
@Table(name = "screener_results",
        uniqueConstraints = @UniqueConstraint(columnNames = {"screen_key", "provider"}))
@Getter
@Setter
public class ScreenerResult extends SavedAnalysis {

    @Column(name = "screen_key", nullable = false, length = 700)
    private String screenKey;
}
