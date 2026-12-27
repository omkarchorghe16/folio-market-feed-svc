package com.stocknews.marketdata.india.market;

import com.stocknews.marketdata.MarketValue;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;

/** One NSE symbol, combined from all providers. Amounts are in rupees. A value no provider has is left out. */
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record IndiaMarketRow(
        String symbol,
        MarketValue<BigDecimal> price,
        MarketValue<BigDecimal> change,
        MarketValue<BigDecimal> changePercentage,
        MarketValue<BigDecimal> open,
        MarketValue<BigDecimal> dayHigh,
        MarketValue<BigDecimal> dayLow,
        MarketValue<BigDecimal> previousClose,
        MarketValue<BigDecimal> volume,
        MarketValue<BigDecimal> marketCap,
        MarketValue<BigDecimal> week52High,
        MarketValue<BigDecimal> week52Low,
        MarketValue<BigDecimal> peRatio,
        MarketValue<BigDecimal> priceToBook,
        MarketValue<BigDecimal> roe,
        MarketValue<BigDecimal> roa,
        MarketValue<BigDecimal> roce,
        MarketValue<String> companyName,
        MarketValue<String> sector,
        MarketValue<String> industry,
        MarketValue<String> description,
        MarketValue<String> assetType,
        MarketValue<IndiaCompanyProfile> company
) {
}
