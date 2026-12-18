package com.stocknews.screener;

/** The market a screen looks at. */
public enum ScreenerMarket {
    US("the United States", "US dollars"),
    INDIA("India", "Indian rupees");

    private final String country;
    private final String currency;

    ScreenerMarket(String country, String currency) {
        this.country = country;
        this.currency = currency;
    }

    public String country() {
        return country;
    }

    public String currency() {
        return currency;
    }
}
