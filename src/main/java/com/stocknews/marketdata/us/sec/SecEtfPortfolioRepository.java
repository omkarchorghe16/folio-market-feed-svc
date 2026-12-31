package com.stocknews.marketdata.us.sec;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SecEtfPortfolioRepository extends JpaRepository<SecEtfPortfolio, String> {
}
