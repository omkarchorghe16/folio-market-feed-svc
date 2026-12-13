package com.stocknews.marketdata.us.market;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.Instant;

/** The rest of a saved FMP company profile: facts that change rarely. */
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record UsCompanyProfile(
        Long profileId,
        String currency,
        String exchangeShortName,
        String exchangeFullName,
        String cik,
        String isin,
        String cusip,
        String ceo,
        String ipoDate,
        Long fullTimeEmployees,
        String phone,
        String address,
        String city,
        String state,
        String zip,
        String image,
        String priceRange,
        BigDecimal lastDividend,
        Long averageVolume,
        Boolean activelyTrading,
        Boolean fund,
        Boolean adr,
        Boolean delisted,
        Instant updatedAt
) {
}
