package com.stocknews.marketdata.us.fmp;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "fmp")
@Data
public class FmpProperties {
    private String baseUrl = "https://financialmodelingprep.com/stable";
    private String apiKey;
    private int dailyRequestLimit = 250;
    private boolean usExchangesOnly = true;
    /**
     * A saved profile is reused for this many days before FMP is asked again (1: only on the day it was saved).
     * Prices come from Finnhub, so company details can be older and the daily quota covers more symbols.
     */
    private int profileRefreshDays = 21;
    /** Time zone whose calendar days count the profile's age. */
    private String profileRefreshTimeZone = "America/Chicago";
}
