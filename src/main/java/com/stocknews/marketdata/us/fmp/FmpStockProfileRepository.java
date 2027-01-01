package com.stocknews.marketdata.us.fmp;

import org.springframework.data.jpa.repository.JpaRepository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

public interface FmpStockProfileRepository extends JpaRepository<FmpStockProfile, Long> {
    List<FmpStockProfile> findAllBySymbolIn(Collection<String> symbols);

    /** Without the other columns, for when many companies are looked up. */
    List<FmpFigures> findFiguresBySymbolIn(Collection<String> symbols);

    record FmpFigures(String symbol, String sector, BigDecimal marketCap) {
    }
}
