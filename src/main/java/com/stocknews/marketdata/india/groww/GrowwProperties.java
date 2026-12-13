package com.stocknews.marketdata.india.groww;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Groww's internal (unofficial, undocumented) mutual fund API, the one groww.in calls for its own pages. It needs no
 * key, can change without notice, and must be called gently: one request at a time and never again after a 429.
 */
@Component
@ConfigurationProperties(prefix = "groww")
@Data
public class GrowwProperties {
    private String baseUrl = "https://groww.in";
    /** Groww answers browsers; a plain Java agent may be refused. */
    private String userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) "
            + "Chrome/131.0 Safari/537.36";
    private int timeoutSeconds = 30;
    /** Funds per list page (Groww gives at most 100). */
    private int pageSize = 100;
    /** Wait between two calls. */
    private long requestIntervalMillis = 1000;
}
