package com.stocknews.repository;

import com.stocknews.model.UpstoxStockFundamentals;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UpstoxStockFundamentalsRepository extends JpaRepository<UpstoxStockFundamentals, Long> {
    Optional<UpstoxStockFundamentals> findBySymbol(String symbol);
}
