package com.stocknews.marketdata.us.sec;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * SEC EDGAR, the free official source of what every US fund holds (no API key). The SEC refuses callers that do not name a
 * contact address, so nothing is asked while {@code contactEmail} is empty.
 */
@Component
@ConfigurationProperties(prefix = "sec")
@Data
public class SecProperties {
    private String baseUrl = "https://www.sec.gov";
    /** Sent to the SEC in the User-Agent of every call, and nowhere else. A secret-file or environment value, never in Git. */
    private String contactEmail = "";
    private int timeoutSeconds = 30;
    /** Funds report once a quarter, so a saved portfolio is reused for this long. */
    private int refreshDays = 7;

    public boolean isConfigured() {
        return contactEmail != null && !contactEmail.isBlank();
    }
}
