package com.stocknews.marketdata.history;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PriceHistoryRepository extends JpaRepository<PriceHistoryRow, String> {
}
