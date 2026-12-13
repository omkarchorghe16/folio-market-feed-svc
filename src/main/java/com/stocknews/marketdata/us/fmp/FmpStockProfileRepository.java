package com.stocknews.marketdata.us.fmp;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface FmpStockProfileRepository extends JpaRepository<FmpStockProfile, Long> {
    List<FmpStockProfile> findAllBySymbolIn(Collection<String> symbols);
}
