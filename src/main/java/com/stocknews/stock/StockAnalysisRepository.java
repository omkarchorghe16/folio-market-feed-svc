package com.stocknews.stock;

import org.springframework.transaction.annotation.Transactional;
import com.stocknews.ai.AiProvider;
import com.stocknews.common.model.SectorMarket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StockAnalysisRepository extends JpaRepository<StockAnalysis, Integer> {

    List<StockAnalysis> findByMarketAndSymbol(SectorMarket market, String symbol);

    Optional<StockAnalysis> findByMarketAndSymbolAndProvider(SectorMarket market, String symbol, AiProvider provider);

    /** Removes the other providers' analyses: a subject keeps only the newest one. */
    @Transactional
    void deleteByMarketAndSymbolAndProviderNot(SectorMarket market, String symbol, AiProvider provider);
}
