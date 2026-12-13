package com.stocknews.common.exception;

import org.springframework.http.HttpStatus;

/** A sync that must not start now (one is running, or the provider's limit pause lasts); the message says why. */
public class SyncRejectedException extends RuntimeException {
    private final HttpStatus status;

    public SyncRejectedException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
