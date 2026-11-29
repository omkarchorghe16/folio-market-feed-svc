package com.stocknews.repository;

import com.stocknews.model.FinnhubMarketData;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FinnhubMarketDataRepository extends JpaRepository<FinnhubMarketData, Long> {
    Optional<FinnhubMarketData> findBySymbol(String symbol);

    List<FinnhubMarketData> findAllBySymbolIn(Collection<String> symbols);
}
