package com.stocknews.stock;

import com.stocknews.ai.SavedAnalysis;
import com.stocknews.common.model.SectorMarket;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * The latest analysis of one stock by one AI provider: one row per market, upper-case ticker and provider, so a stock
 * has at most one Gemini and one Groq analysis, whichever watchlists it is in. generated_at is when the prompt last
 * ran. Named stock_ai_analyses so it stays apart from folio-portfolio-api's stock_* tables.
 */
@Entity
@Table(name = "stock_ai_analyses",
        uniqueConstraints = @UniqueConstraint(columnNames = {"market", "symbol", "provider"}))
@Getter
@Setter
public class StockAnalysis extends SavedAnalysis {

    @Enumerated(EnumType.STRING)
    @Column(name = "market", nullable = false, length = 10)
    private SectorMarket market;

    @Column(name = "symbol", nullable = false, length = 30)
    private String symbol;

    /** The company's name as the watchlist showed it, for reading the table. */
    @Column(name = "company_name", length = 150)
    private String companyName;
}
