package com.stocknews.job;

/** The scheduled jobs an administrator can switch on. All are off until then. */
public enum ScheduledJob {
    DIGEST("News digest", "Weekdays 09:00 (Chicago)",
            "Collects the latest US and India market news from the news providers, drops what was already sent, and sends one digest "
                    + "for each market to Slack, Telegram and WhatsApp. Channels that are not set up are skipped."),
    US_SYMBOLS("US symbol list", "Every day 06:00 (New York)",
            "Downloads the list of every US stock and ETF from Nasdaq Trader and replaces the saved one. The stock search and "
                    + "\"Add stocks\" on the US watchlist use it. If the download fails, the previous list stays."),
    INDIA_SYMBOLS("India symbol list", "Sundays 06:00 (India)",
            "Downloads the NSE lists (companies, small companies, ETFs, trusts) and the companies that are only on BSE. The stock "
                    + "search and \"Add stocks\" on the India watchlist use them. If the download fails, the previous lists stay."),
    MUTUAL_FUND_LIST("Mutual fund prices", "Every day 06:30 (India)",
            "Reads the list of every mutual fund from Groww (about 18 calls) and saves its latest NAV, size and short returns. The "
                    + "Mutual Funds page and the value of the funds in your portfolio use them. Skipped while Groww's limit pause lasts."),
    MUTUAL_FUND_DETAILS("Mutual fund details", "Sundays 02:00 (India)",
            "Reads the list and then every fund's holdings, managers, costs and Regular plan from Groww. Takes about an hour in the "
                    + "background; funds read in the last 7 days are skipped. The fund pages and the overlap of your funds use them. "
                    + "Skipped while Groww's limit pause lasts.");

    private final String title;
    private final String schedule;
    private final String description;

    ScheduledJob(String title, String schedule, String description) {
        this.title = title;
        this.schedule = schedule;
        this.description = description;
    }

    public String title() {
        return title;
    }

    /** The default time, in words. */
    public String schedule() {
        return schedule;
    }

    public String description() {
        return description;
    }
}
