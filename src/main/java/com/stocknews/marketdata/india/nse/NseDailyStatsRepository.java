package com.stocknews.marketdata.india.nse;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.Optional;

public interface NseDailyStatsRepository extends JpaRepository<NseDailyStats, String> {
    @Query("select max(stats.tradeDate) from NseDailyStats stats")
    Optional<LocalDate> findLatestTradeDate();
}
