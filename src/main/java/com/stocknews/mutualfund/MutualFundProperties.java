package com.stocknews.mutualfund;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** The mutual fund catalog synced from Groww into the mf_* tables. */
@Component
@ConfigurationProperties(prefix = "mutual-funds")
@Data
public class MutualFundProperties {
    /** A fund's details are fetched again only when older than this, unless a sync is forced. */
    private int detailRefreshDays = 7;
    /** No call to the provider for this long after it answered 429 and named no wait. */
    private int limitPauseMinutes = 60;
    /** Run a full sync at startup when the catalog is empty. */
    private boolean syncOnStartup = true;
    /** Most rows a list request may ask for. */
    private int maxPageSize = 500;
}
