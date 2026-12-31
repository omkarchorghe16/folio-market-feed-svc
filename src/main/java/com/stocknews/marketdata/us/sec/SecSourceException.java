package com.stocknews.marketdata.us.sec;

/** The SEC gave no usable answer. */
public class SecSourceException extends RuntimeException {
    public SecSourceException(String message, Throwable cause) {
        super(message, cause);
    }
}
