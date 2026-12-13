package com.stocknews.etf;

import com.stocknews.ai.AiProvider;
import com.stocknews.common.model.SectorMarket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EtfTypeAnalysisRepository extends JpaRepository<EtfTypeAnalysis, Integer> {

    List<EtfTypeAnalysis> findByMarketAndTypeKey(SectorMarket market, String typeKey);

    Optional<EtfTypeAnalysis> findByMarketAndTypeKeyAndProvider(SectorMarket market, String typeKey, AiProvider provider);
}
