package com.stocknews.etf;

/**
 * One request's share of an ETF type analysis, with its answer's schema and size limits. CORE is written by every
 * provider; EXTRA and STOCKS only by one with enough free quota (Gemini), as with the sector analyses.
 */
public enum EtfTypePart {
    CORE("research/schemas/etf-type-analysis-schema.json", """
            summary: at most 80 words. usedFor: 3 to 5 short phrases. boundaries: at most 40 words. categoryStats: 4 \
            to 6 figures such as number of ETFs, total assets and the underlying market's size, each with its as-of \
            date in the note. composition: 4 to 7 shares that add up to 100. topHoldings: up to 6 with their weight. \
            drivers: 4 to 6. risks: 6 to 8. etfs: up to 10 of this type listed in this market, the largest first; \
            prefer the tickers the analyst keeps, and add another only if you are sure it exists and is active. \
            bestEtfs: up to 5, picked for low cost, tight tracking, liquidity and diversification. verdict: an \
            assessment of the ETF type, not of any investment. Use null for a share you cannot estimate and the text \
            "Not available" for a figure you do not know. Texts: at most 25 words each; reasoning: at most 60 words."""),
    EXTRA("research/schemas/etf-type-analysis-extra-schema.json", """
            This answer covers the rest of the analysis only. lifeCycle: the stage of the underlying market and what \
            drives its returns. performance: returns for 4 to 6 periods against the broad market benchmark, 3 to 5 \
            risk figures such as volatility and maximum drawdown, and the as-of date. valuation: 3 to 5 metrics that \
            suit the type (P/E for stocks, yield and duration for bonds, price against its average for commodities). \
            costs: the expense ratio range, tracking, liquidity and up to 4 hidden costs. worstEtfs: up to 3 to \
            avoid, each with the reason. issuers: up to 6 ETF providers with their share of assets. tax: how the \
            type is taxed in this market and any cross-border issue. comparisons: 3 related ETF types. fundAlternatives: \
            up to 5 index or mutual funds for the same exposure. howItWorks: 4 to 6 steps from investor to underlying \
            assets and back. structure: replication, creation and redemption and income, at most 60 words. indices: 2 \
            to 4 main indices. countries: up to 6 countries or regions of the exposure. developments: 3 to 5, newest \
            first. calendarYears: the last 6 calendar years in order. sources: up to 6 kinds of source the analyst \
            should check, never links. Use null for a figure you cannot estimate. Texts: at most 25 words each; \
            reasoning: at most 60 words."""),
    STOCKS("research/schemas/sector-stocks-schema.json", """
            This answer covers the stocks held by ETFs of this type only. stocks: companies these ETFs hold, up to 10 \
            LARGE, 10 MID and 10 SMALL capitalisation ones as this market draws those lines, the largest weight first \
            in each size; leave a size out when the type holds none of it, and give fewer rather than invent one. \
            sector: the company's sector. weightPercent: the company's estimated weight in a typical ETF of this type. \
            marketCap, peRatio, returnOnEquity, revenueGrowth (yearly) and dividendYield: short estimates with units, \
            or "Not available". For a type that holds no companies, such as gold or bonds, give an empty list.""");

    private final String schemaPath;
    private final String limits;

    EtfTypePart(String schemaPath, String limits) {
        this.schemaPath = schemaPath;
        this.limits = limits;
    }

    String schemaPath() {
        return schemaPath;
    }

    String limits() {
        return limits;
    }
}
