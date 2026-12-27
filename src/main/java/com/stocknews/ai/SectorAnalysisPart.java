package com.stocknews.ai;

/**
 * One request's share of an analysis, with its answer's schema and size limits. CORE is required; the others are
 * extra sections that only a provider with enough free quota writes.
 */
public enum SectorAnalysisPart {
    CORE("research/schemas/sector-analysis-schema.json", """
            summary and businessModel: at most 80 words each. keyMetrics: 4 to 6. marketSize: 6 to 8 years in order, \
            past years then forecasts. segments: 4 to 7 shares that add up to 100. industries: the 5 to 10 \
            industries inside the sector, with expected yearly growth in percent. valueChain: 4 to 6 stages from \
            inputs to customers, at most 4 players each. companies: 6 to 10 listed companies of this market, with \
            exchange ticker. growthDrivers and risks: 4 each. swot: 3 each. developments: 4 to 6, newest first. \
            Descriptions and details: at most 25 words each."""),
    COMPETITION("research/schemas/sector-competition-schema.json", """
            This answer covers the global landscape, competition and profitability only. countries: 5 to 8 leading \
            countries with their share of the world sector in percent, at most 4 companies each. resourceControl: 3 \
            to 6 key materials or technologies. fiveForces: each of the five once. competitors: 5 to 8 listed \
            companies of this market whose own main business is this sector or a niche of it, never a generic name \
            or a group for which it is a side business; name the niche in businessModel; peRatio: trailing P/E as a \
            number, "Loss-making" or "Not available". profitability: 5 to 7 typical sector ranges such as margins, return on capital \
            and leverage. costStructure: 4 to 7 cost shares that add up to 100. Use null for a share you cannot \
            estimate. Texts: at most 25 words each."""),
    OUTLOOK("research/schemas/sector-outlook-schema.json", """
            This answer covers the life cycle, demand, regulation, opportunities and risks only. demandDrivers: 6 to \
            8. regulation: 4 to 6. regulators: at most 6. opportunities: 6 to 9 across the three buckets. riskMap: 8 \
            to 10. verdict: an assessment of the sector, not of any investment. Texts: at most 25 words each; reason \
            and reasoning: at most 60 words."""),
    STOCKS("research/schemas/sector-stocks-schema.json", """
            This answer covers the stocks of the sector only. stocks: listed companies of this market in the sector, \
            up to 10 LARGE, 10 MID and 10 SMALL capitalisation ones as this market draws those lines, the largest \
            first in each size. Give fewer rather than invent one. sector: the company's industry inside this sector. \
            weightPercent: the company's estimated share of the sector's total listed market value in this market. \
            marketCap, peRatio, returnOnEquity, revenueGrowth (yearly) and dividendYield: short estimates with units, \
            or "Not available"."""),
    SECTIONS("research/schemas/sector-sections-schema.json", """
            This answer covers only the parts of the owner's prompt that the other answers cannot hold (for example \
            products and what each earns, customers and partners, the inputs or prerequisites to build them, the sector's \
            fundamentals, news, or anything else the prompt asks for): sections, one object per part with title, text \
            (at most 80 words), bullets (at most 10, at most 25 words each) and, for a table, columns (at most 8) and \
            rows (at most 15, each with its cells); leave what a part does not use empty. Write no web links: the news \
            found for this sector comes with the request, so describe it in a section instead.""");

    private final String schemaPath;
    private final String limits;

    SectorAnalysisPart(String schemaPath, String limits) {
        this.schemaPath = schemaPath;
        this.limits = limits;
    }

    public String schemaPath() {
        return schemaPath;
    }

    String limits() {
        return limits;
    }
}
