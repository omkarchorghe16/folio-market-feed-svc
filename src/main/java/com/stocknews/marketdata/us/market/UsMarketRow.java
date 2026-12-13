package com.stocknews.marketdata.us.market;

import com.stocknews.marketdata.MarketValue;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;

/** One US symbol, combined from all providers. A value no provider has is left out. */
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record UsMarketRow(
        String symbol,
        MarketValue<BigDecimal> price,
        MarketValue<BigDecimal> change,
        MarketValue<BigDecimal> changePercentage,
        MarketValue<BigDecimal> open,
        MarketValue<BigDecimal> dayHigh,
        MarketValue<BigDecimal> dayLow,
        MarketValue<BigDecimal> previousClose,
        MarketValue<Long> volume,
        MarketValue<BigDecimal> marketCap,
        MarketValue<BigDecimal> peRatio,
        MarketValue<BigDecimal> eps,
        MarketValue<BigDecimal> beta,
        MarketValue<BigDecimal> week52High,
        MarketValue<BigDecimal> week52Low,
        MarketValue<String> companyName,
        MarketValue<String> sector,
        MarketValue<String> industry,
        MarketValue<String> exchange,
        MarketValue<String> country,
        MarketValue<String> website,
        MarketValue<String> description,
        MarketValue<Boolean> etf,
        MarketValue<UsCompanyProfile> company
) {
}
