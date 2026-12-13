package com.stocknews.common.exception;

import org.springframework.http.HttpStatus;

/** An analysis that must not be requested now; the message tells the user why. */
public class ResearchRejectedException extends RuntimeException {
    private final HttpStatus status;

    public ResearchRejectedException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
