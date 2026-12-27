package com.stocknews.marketdata.us.twelvedata;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TwelveDataQuoteRepository extends JpaRepository<TwelveDataQuote, String> {
}
