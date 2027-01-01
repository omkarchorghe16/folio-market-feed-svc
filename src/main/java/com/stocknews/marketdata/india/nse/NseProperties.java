package com.stocknews.marketdata.india.nse;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * NSE's free, official files (no API key): the symbol lists, which a weekly job downloads into the table
 * {@code listed_symbols}, and the daily market files saved in {@code nse_daily_stats}.
 */
@Component
@ConfigurationProperties(prefix = "nse")
@Data
public class NseProperties {
    /** All equities listed on NSE: SYMBOL, NAME OF COMPANY, SERIES, ..., ISIN NUMBER. */
    private String equityListUrl = "https://nsearchives.nseindia.com/content/equities/EQUITY_L.csv";
    /** Small companies on NSE Emerge, not in the equity list: SYMBOL, NAME_OF_COMPANY, SERIES, ..., ISIN_NUMBER. */
    private String smeListUrl = "https://nsearchives.nseindia.com/emerge/corporates/content/SME_EQUITY_L.csv";
    /** All ETFs listed on NSE: Symbol, Underlying, SecurityName, ..., ISINNumber. */
    private String etfListUrl = "https://nsearchives.nseindia.com/content/equities/eq_etfseclist.csv";
    /** Prices of each trading day; the dates in these four are written as {ddMMyyyy} or {ddMMyy}. */
    private String dailyPricesUrl =
            "https://nsearchives.nseindia.com/products/content/sec_bhavdata_full_{ddMMyyyy}.csv";
    private String dailyPeUrl = "https://nsearchives.nseindia.com/content/equities/peDetail/PE_{ddMMyy}.csv";
    private String dailyWeek52Url =
            "https://nsearchives.nseindia.com/content/CM_52_wk_High_low_{ddMMyyyy}.csv";
    /** Holds, among others, the market cap file. */
    private String dailyZipUrl = "https://nsearchives.nseindia.com/archives/equities/bhavcopy/pr/PR{ddMMyy}.zip";
    /** Coming board meetings of every company, and coming dividends, bonus shares and splits. */
    private String eventCalendarUrl = "https://www.nseindia.com/api/event-calendar?index=equities";
    private String corporateActionsUrl = "https://www.nseindia.com/api/corporates-corporateActions?index=equities";
    /** NSE rejects requests that do not look like they come from a browser. */
    private String userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/130.0 Safari/537.36";
    private int timeoutSeconds = 30;
    /** Download the lists when the application starts and one of them is not in the database yet. */
    private boolean syncOnStartup = true;
}
