package com.stocknews.repository;

import com.stocknews.model.AiProvider;
import com.stocknews.model.SectorMarket;
import com.stocknews.model.StockAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StockAnalysisRepository extends JpaRepository<StockAnalysis, Integer> {

    List<StockAnalysis> findByMarketAndSymbol(SectorMarket market, String symbol);

    Optional<StockAnalysis> findByMarketAndSymbolAndProvider(SectorMarket market, String symbol, AiProvider provider);
}
