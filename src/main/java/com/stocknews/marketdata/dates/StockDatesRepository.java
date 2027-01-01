package com.stocknews.marketdata.dates;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StockDatesRepository extends JpaRepository<StockDatesRow, String> {
}
