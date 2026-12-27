package com.stocknews.marketdata.symbols;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.Instant;

/**
 * One security of one downloaded list. {@link ListedSymbolService} replaces a whole list at a time (with plain SQL, as a list
 * has thousands of rows), so a row is never edited.
 */
@Entity
@Table(name = "listed_symbols")
@IdClass(ListedSymbol.Key.class)
@Getter
@NoArgsConstructor
public class ListedSymbol {
    static final int NAME_LENGTH = 500;

    /** A symbol appears once in a list, but can be in several lists. */
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private static final long serialVersionUID = 1L;
        private SymbolSource source;
        private String symbol;
    }

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "source", length = 30, columnDefinition = "varchar(30)")
    private SymbolSource source;

    @Id
    @Column(name = "symbol", length = 40)
    private String symbol;

    @Column(name = "name", length = NAME_LENGTH)
    private String name;

    @Column(name = "etf", nullable = false)
    private boolean etf;

    @Column(name = "exchange", length = 30)
    private String exchange;

    @Column(name = "series", length = 10)
    private String series;

    @Column(name = "isin", length = 20)
    private String isin;

    /** When the list was downloaded. */
    @Column(name = "synced_at", nullable = false)
    private Instant syncedAt;

    ListedSymbolRow toRow() {
        return new ListedSymbolRow(symbol, name, etf, exchange, series, isin);
    }
}
