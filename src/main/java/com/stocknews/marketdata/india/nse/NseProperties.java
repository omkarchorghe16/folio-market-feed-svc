package com.stocknews.marketdata.india.nse;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * NSE's free, official symbol lists (no API key). A weekly job downloads them into the
 * table {@code listed_symbols}, which the symbol search endpoint reads.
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
    /** NSE rejects requests that do not look like they come from a browser. */
    private String userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/130.0 Safari/537.36";
    private int timeoutSeconds = 30;
    /** Download the lists when the application starts and one of them is not in the database yet. */
    private boolean syncOnStartup = true;
}
