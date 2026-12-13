package com.stocknews.marketdata.india.market;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;

/** The rest of a saved Tapetide profile: facts, growth and analyst figures. Amounts are in rupees. */
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record IndiaCompanyProfile(
        String exchange,
        String isin,
        String website,
        String ceo,
        BigDecimal fullTimeEmployees,
        String ipoDate,
        Boolean activelyTrading,
        String updatedAt,
        BigDecimal marketCap,
        BigDecimal eps,
        BigDecimal dividendYield,
        BigDecimal debtToEquity,
        BigDecimal revenueGrowth,
        BigDecimal earningsGrowth,
        BigDecimal week52High,
        BigDecimal week52Low,
        BigDecimal rsi14,
        String nseSymbol,
        String bseCode,
        String basicIndustry,
        String macroSector,
        String marketCapCategory,
        Boolean fnoListed,
        BigDecimal faceValue,
        BigDecimal bookValue,
        BigDecimal sharesOutstanding,
        BigDecimal promoterHolding,
        BigDecimal salesTtm,
        BigDecimal netProfitTtm,
        BigDecimal peerMedianPE,
        String latestQuarter,
        BigDecimal salesGrowthQoQ,
        BigDecimal salesGrowthYoY,
        BigDecimal profitGrowthQoQ,
        BigDecimal profitGrowthYoY,
        BigDecimal salesCagr3y,
        BigDecimal salesCagr5y,
        BigDecimal profitCagr3y,
        BigDecimal profitCagr5y,
        BigDecimal roe3y,
        BigDecimal priceCagr1y,
        BigDecimal priceCagr3y,
        BigDecimal priceCagr5y,
        String analystRatings,
        BigDecimal analystBuyPercent,
        BigDecimal analystCount,
        String pros,
        String cons
) {
}
