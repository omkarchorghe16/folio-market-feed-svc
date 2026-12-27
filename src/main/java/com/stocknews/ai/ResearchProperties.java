package com.stocknews.ai;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Limits on AI sector analyses. The app has no login, so these protect the providers' free quotas. */
@Component
@ConfigurationProperties(prefix = "research")
@Data
public class ResearchProperties {
    /** Calls to one provider in any 24 hours. */
    private int dailyCallLimit = 50;
    /** The same for Gemini, which has several models, each with its own free quota. */
    private int geminiDailyCallLimit = 200;
    /** A saved analysis younger than this cannot be fetched again. */
    private int cooldownSeconds = 60;
    /** Pause after a provider's rate limit answer that names no waiting time. */
    private int pauseMinutes = 5;
    /** Writing an analysis takes much longer than other API calls. */
    private int timeoutSeconds = 120;
    /** The editable analysis prompt: classpath:... (built into the jar) or file:... */
    private String promptLocation = "classpath:research/prompts/sector-analysis-prompt.txt";
    /** The editable IPO analysis prompt, like promptLocation. Keep it short: Groq drops a prompt over its limit. */
    private String ipoPromptLocation = "classpath:research/prompts/ipo-analysis-prompt.txt";
    private String etfTypePromptLocation = "classpath:research/prompts/etf-type-analysis-prompt.txt";
    /** The editable crypto analysis prompt, like promptLocation. */
    private String cryptoPromptLocation = "classpath:research/prompts/crypto-analysis-prompt.txt";
    /** The editable stock screener prompt, like promptLocation. */
    private String screenerPromptLocation = "classpath:research/prompts/screener-prompt.txt";
    /** The editable analysis prompt of a single ETF, like promptLocation. */
    private String etfPromptLocation = "classpath:research/prompts/etf-analysis-prompt.txt";

    /** The editable analysis prompt of a single stock (watchlist AI button), like promptLocation. */
    private String stockPromptLocation = "classpath:research/prompts/stock-analysis-prompt.txt";
    /** The editable analysis prompts of a mutual fund category and of a single fund, like promptLocation. */
    private String mfCategoryPromptLocation = "classpath:research/prompts/mf-category-analysis-prompt.txt";
    private String mfFundPromptLocation = "classpath:research/prompts/mf-fund-analysis-prompt.txt";

    /** Calls to this provider in any 24 hours. */
    public int dailyCallLimitOf(AiProvider provider) {
        return provider == AiProvider.GEMINI ? geminiDailyCallLimit : dailyCallLimit;
    }
}
