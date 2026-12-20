package com.stocknews.research;

import com.stocknews.common.model.SectorMarket;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RemovedResearchSectorRepository extends JpaRepository<RemovedResearchSector, Integer> {
    boolean existsByMarketAndKey(SectorMarket market, String key);

    void deleteByMarketAndKey(SectorMarket market, String key);
}
