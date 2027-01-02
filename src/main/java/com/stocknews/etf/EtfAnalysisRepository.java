package com.stocknews.etf;

import org.springframework.transaction.annotation.Transactional;
import com.stocknews.ai.AiProvider;
import com.stocknews.common.model.SectorMarket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EtfAnalysisRepository extends JpaRepository<EtfAnalysis, Integer> {

    List<EtfAnalysis> findByMarketAndSymbol(SectorMarket market, String symbol);

    List<EtfAnalysis> findByMarketAndSymbolIn(SectorMarket market, Collection<String> symbols);

    Optional<EtfAnalysis> findByMarketAndSymbolAndProvider(SectorMarket market, String symbol, AiProvider provider);

    /** Removes the other providers' analyses: a subject keeps only the newest one. */
    @Transactional
    void deleteByMarketAndSymbolAndProviderNot(SectorMarket market, String symbol, AiProvider provider);

    List<EtfAnalysis> findTop40ByMarketOrderByGeneratedAtDesc(SectorMarket market);
}
