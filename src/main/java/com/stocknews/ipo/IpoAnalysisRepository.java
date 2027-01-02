package com.stocknews.ipo;

import org.springframework.transaction.annotation.Transactional;
import com.stocknews.ai.AiProvider;
import com.stocknews.common.model.SectorMarket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface IpoAnalysisRepository extends JpaRepository<IpoAnalysis, Integer> {

    List<IpoAnalysis> findByMarketAndIpoKey(SectorMarket market, String ipoKey);

    Optional<IpoAnalysis> findByMarketAndIpoKeyAndProvider(SectorMarket market, String ipoKey, AiProvider provider);

    /** Removes the other providers' analyses: a subject keeps only the newest one. */
    @Transactional
    void deleteByMarketAndIpoKeyAndProviderNot(SectorMarket market, String ipoKey, AiProvider provider);

    List<IpoAnalysis> findTop40ByMarketOrderByGeneratedAtDesc(SectorMarket market);
}
