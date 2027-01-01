package com.stocknews.marketdata.us.finnhub;

import org.springframework.data.jpa.repository.JpaRepository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface FinnhubStockProfileRepository extends JpaRepository<FinnhubStockProfile, Long> {
    List<FinnhubStockProfile> findAllBySymbolIn(Collection<String> symbols);

    /** Without the other columns, for when many companies are looked up. */
    List<ProfileFigures> findFiguresBySymbolIn(Collection<String> symbols);

    record ProfileFigures(String symbol, String industry, String currency, BigDecimal marketCapitalization,
                          LocalDateTime updatedAt) {
    }
}
