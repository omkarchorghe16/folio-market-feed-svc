package com.stocknews.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** The IPO page: how long provider answers are reused and how far the US calendar looks. */
@Component
@ConfigurationProperties(prefix = "ipo")
@Data
public class IpoProperties {
    /** An IPO list or detail is reused for this long, so a busy page cannot use up the providers' rate limits. */
    private int cacheMinutes = 15;
    /** The US calendar starts this many days before today when the request names no start. */
    private int usDaysBack = 45;
    /** The US calendar ends this many days after today when the request names no end. */
    private int usDaysAhead = 120;
    /** Upstox answers 30 IPOs per page at most; this many pages are read for one list. */
    private int indiaMaxPages = 3;
}
