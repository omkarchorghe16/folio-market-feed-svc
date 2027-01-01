package com.stocknews.etf;

import com.stocknews.common.model.SectorMarket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface EtfSplitRepository extends JpaRepository<EtfSplit, Integer> {

    List<EtfSplit> findByMarketAndSymbolIn(SectorMarket market, Collection<String> symbols);
}
