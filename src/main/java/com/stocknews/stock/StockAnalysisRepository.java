package com.stocknews.stock;

import com.stocknews.ai.AiProvider;
import com.stocknews.common.model.SectorMarket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StockAnalysisRepository extends JpaRepository<StockAnalysis, Integer> {

    List<StockAnalysis> findByMarketAndSymbol(SectorMarket market, String symbol);

    Optional<StockAnalysis> findByMarketAndSymbolAndProvider(SectorMarket market, String symbol, AiProvider provider);
}
