package com.stocknews.repository;

import com.stocknews.model.AiProvider;
import com.stocknews.model.EtfAnalysis;
import com.stocknews.model.SectorMarket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EtfAnalysisRepository extends JpaRepository<EtfAnalysis, Integer> {

    List<EtfAnalysis> findByMarketAndSymbol(SectorMarket market, String symbol);

    Optional<EtfAnalysis> findByMarketAndSymbolAndProvider(SectorMarket market, String symbol, AiProvider provider);
}
