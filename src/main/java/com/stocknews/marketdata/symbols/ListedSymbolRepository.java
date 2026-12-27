package com.stocknews.marketdata.symbols;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ListedSymbolRepository extends JpaRepository<ListedSymbol, ListedSymbol.Key> {
    List<ListedSymbol> findAllBySourceOrderBySymbol(SymbolSource source);

    boolean existsBySource(SymbolSource source);
}
