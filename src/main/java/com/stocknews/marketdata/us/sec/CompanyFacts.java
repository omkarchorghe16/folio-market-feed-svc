package com.stocknews.marketdata.us.sec;

import java.math.BigDecimal;

/**
 * What is known about a company an ETF holds; missing values are null.
 *
 * @param sector    as the source writes it, a sector or an industry
 * @param marketCap in US dollars; roughly, when the company reports in another currency
 * @param size      only for a company of the fixed list, which has no market value
 */
public record CompanyFacts(String sector, BigDecimal marketCap, CompanySize size) {
    static final CompanyFacts NONE = new CompanyFacts(null, null, null);

    /** LARGE: from 10 billion US dollars. MID: from 2 billion. SMALL: below. */
    public enum CompanySize { LARGE, MID, SMALL }

    boolean isComplete() {
        return sector != null && (marketCap != null || size != null);
    }
}
