package com.stocknews.ipo;

import com.stocknews.ai.AiProvider;
import com.stocknews.common.model.SectorMarket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface IpoAnalysisRepository extends JpaRepository<IpoAnalysis, Integer> {

    List<IpoAnalysis> findByMarketAndIpoKey(SectorMarket market, String ipoKey);

    Optional<IpoAnalysis> findByMarketAndIpoKeyAndProvider(SectorMarket market, String ipoKey, AiProvider provider);
}
