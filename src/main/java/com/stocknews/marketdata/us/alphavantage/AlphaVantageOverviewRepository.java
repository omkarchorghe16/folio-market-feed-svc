package com.stocknews.marketdata.us.alphavantage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface AlphaVantageOverviewRepository extends JpaRepository<AlphaVantageOverview, Long> {
    List<AlphaVantageOverview> findAllBySymbolIn(Collection<String> symbols);
}
