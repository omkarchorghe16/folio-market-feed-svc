package com.stocknews.prompt;

import com.stocknews.ai.ResearchProperties;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/** The editable AI analysis prompts: one per text file under resources/research. */
public enum PromptKey {
    SECTOR("sector-analysis", "Sector analysis prompt", "Sectors page: a sector or industry.",
            ResearchProperties::getPromptLocation,
            "{{sector}}", "{{description}}", "{{country}}", "{{currency}}", "{{date}}",
            "[SECTOR]", "[COUNTRY/REGION]", "[today's date]"),
    IPO("ipo-analysis", "IPO analysis prompt", "IPO page: one IPO.",
            ResearchProperties::getIpoPromptLocation,
            "{{company}}", "{{symbol}}", "{{country}}", "{{currency}}", "{{date}}", "{{details}}"),
    ETF("etf-analysis", "ETF analysis prompt", "ETF page: a single ETF.",
            ResearchProperties::getEtfPromptLocation,
            "{{symbol}}", "{{subject}}", "{{types}}", "{{country}}", "{{exchange}}", "{{currency}}", "{{date}}",
            "{{details}}"),
    ETF_TYPE("etf-type-analysis", "ETF type analysis prompt", "ETF page: an ETF type such as S&P 500.",
            ResearchProperties::getEtfTypePromptLocation,
            "{{type}}", "{{country}}", "{{currency}}", "{{date}}", "{{symbols}}", "{{details}}",
            "[ETF TYPE]", "[COUNTRY/REGION]", "[today's date]"),
    STOCK("stock-analysis", "Stock analysis prompt", "Watchlists: the AI button of a company.",
            ResearchProperties::getStockPromptLocation,
            "{{symbol}}", "{{name}}", "{{subject}}", "{{country}}", "{{exchange}}", "{{currency}}", "{{sector}}",
            "{{industry}}", "{{date}}", "{{details}}"),
    CRYPTO("crypto-analysis", "Crypto analysis prompt", "Crypto page: a coin or a group of coins.",
            ResearchProperties::getCryptoPromptLocation,
            "{{kind}}", "{{subject}}", "{{country}}", "{{currency}}", "{{date}}", "{{symbols}}", "{{details}}"),
    SCREENER("screener", "Stock screener prompt", "Stock screener page: the list of stocks for the chosen filters.",
            ResearchProperties::getScreenerPromptLocation,
            "{{market}}", "{{country}}", "{{currency}}", "{{date}}", "{{filters}}"),
    MF_CATEGORY("mf-category-analysis", "Mutual fund category prompt", "Mutual Funds page: a fund category.",
            ResearchProperties::getMfCategoryPromptLocation,
            "{{kind}}", "{{subject}}", "{{group}}", "{{category}}", "{{amc}}", "{{date}}", "{{facts}}"),
    MF_FUND("mf-fund-analysis", "Mutual fund analysis prompt", "Mutual Funds page: a single fund.",
            ResearchProperties::getMfFundPromptLocation,
            "{{kind}}", "{{subject}}", "{{group}}", "{{category}}", "{{amc}}", "{{date}}", "{{facts}}");

    private final String id;
    private final String title;
    private final String description;
    private final Function<ResearchProperties, String> location;
    private final List<String> placeholders;

    PromptKey(String id, String title, String description, Function<ResearchProperties, String> location,
            String... placeholders) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.location = location;
        this.placeholders = List.of(placeholders);
    }

    /** The key in URLs and in the database. */
    public String id() {
        return id;
    }

    public String title() {
        return title;
    }

    public String description() {
        return description;
    }

    public List<String> placeholders() {
        return placeholders;
    }

    String location(ResearchProperties properties) {
        return location.apply(properties);
    }

    public static Optional<PromptKey> fromId(String id) {
        return Arrays.stream(values()).filter(key -> key.id.equals(id)).findFirst();
    }
}
