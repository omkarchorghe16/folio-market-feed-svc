package com.stocknews.job;

/** The scheduled jobs an administrator can switch on. All are off until then. */
public enum ScheduledJob {
    DIGEST("News digest", "Weekdays 09:00 (Chicago)", "Sends the news of both markets to Slack, Telegram and WhatsApp."),
    US_SYMBOLS("US symbol list", "Every day 06:00 (New York)", "Downloads the list of US stocks and ETFs that the search uses."),
    INDIA_SYMBOLS("India symbol list", "Sundays 06:00 (India)", "Downloads the NSE and BSE lists of stocks and ETFs that the search uses."),
    MUTUAL_FUND_LIST("Mutual fund prices", "Every day 06:30 (India)", "Updates prices, sizes and short returns of every fund."),
    MUTUAL_FUND_DETAILS("Mutual fund details", "Sundays 02:00 (India)", "Updates holdings, managers and costs of every fund. Takes about an hour.");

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
