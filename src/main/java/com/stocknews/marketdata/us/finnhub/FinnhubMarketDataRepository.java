package com.stocknews.marketdata.us.finnhub;

import org.springframework.data.jpa.repository.JpaRepository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FinnhubMarketDataRepository extends JpaRepository<FinnhubMarketData, Long> {
    Optional<FinnhubMarketData> findBySymbol(String symbol);

    List<FinnhubMarketData> findAllBySymbolIn(Collection<String> symbols);

    /** Without the other columns, for when many companies are looked up. */
    List<FinnhubFigures> findFiguresBySymbolIn(Collection<String> symbols);

    record FinnhubFigures(String symbol, String industry, BigDecimal marketCap) {
    }
}
