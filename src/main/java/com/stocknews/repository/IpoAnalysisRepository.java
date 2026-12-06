package com.stocknews.repository;

import com.stocknews.model.AiProvider;
import com.stocknews.model.IpoAnalysis;
import com.stocknews.model.SectorMarket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface IpoAnalysisRepository extends JpaRepository<IpoAnalysis, Integer> {

    List<IpoAnalysis> findByMarketAndIpoKey(SectorMarket market, String ipoKey);

    Optional<IpoAnalysis> findByMarketAndIpoKeyAndProvider(SectorMarket market, String ipoKey, AiProvider provider);
}
