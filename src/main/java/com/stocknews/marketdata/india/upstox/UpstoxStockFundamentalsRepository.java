package com.stocknews.marketdata.india.upstox;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UpstoxStockFundamentalsRepository extends JpaRepository<UpstoxStockFundamentals, Long> {
    Optional<UpstoxStockFundamentals> findBySymbol(String symbol);

    List<UpstoxStockFundamentals> findAllBySymbolIn(Collection<String> symbols);
}
