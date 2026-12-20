package com.stocknews.common.resilience;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Settings of the circuit breaker per provider host and of the retry of a GET (see application.yml). */
@Component
@ConfigurationProperties(prefix = "resilience")
@Data
public class ResilienceProperties {
    /** Share of failed calls in the window, in percent, from which the circuit opens. */
    private int failureRatePercent = 50;
    /** The last calls the failure rate is measured on. */
    private int windowSize = 10;
    /** Fewer calls than this never open the circuit. */
    private int minimumCalls = 5;
    /** How long an open circuit refuses calls before it lets two test calls through. */
    private int openSeconds = 30;
    /** Total tries of a GET; 1 means no retry. */
    private int retryAttempts = 2;
    /** First wait before a retry in milliseconds; each further wait doubles, with up to half of it added or removed at random. */
    private int retryWaitMillis = 400;
}
