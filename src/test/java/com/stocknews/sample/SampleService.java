package com.stocknews.sample;

import org.springframework.stereotype.Service;

/** Target for LoggingAspectTest, outside the logging package that the aspect excludes. */
@Service
public class SampleService {
    public String quote(String symbol) {
        return "quote " + symbol;
    }

    public void fail(RuntimeException exception) {
        throw exception;
    }
}
