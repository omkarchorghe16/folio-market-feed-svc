package com.stocknews.auth;

/** The access token is missing, not ours, changed, expired or cannot be checked now. */
public class InvalidTokenException extends RuntimeException {

    public InvalidTokenException(String message) {
        super(message);
    }
}
