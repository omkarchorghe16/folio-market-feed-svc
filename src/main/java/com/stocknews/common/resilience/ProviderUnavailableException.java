package com.stocknews.common.resilience;

import java.io.IOException;

/**
 * Thrown instead of a call to a provider whose circuit is open. It is an {@link IOException}, so RestClient reports it
 * like any network failure and every caller's existing handling (saved rows, 502/503) applies.
 */
public class ProviderUnavailableException extends IOException {
    public ProviderUnavailableException(String host) {
        super("Provider " + host + " is temporarily unavailable after repeated failures; try again shortly");
    }
}
