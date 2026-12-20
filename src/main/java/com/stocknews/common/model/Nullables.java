package com.stocknews.common.model;

/** The value of a call that Spring declares as possibly null but that this application's callback always fills. */
public final class Nullables {
    private Nullables() {
    }

    /** @throws IllegalStateException when the value is null, naming {@code what} */
    public static <T> T required(T value, String what) {
        if (value == null) {
            throw new IllegalStateException("No " + what + " was returned");
        }
        return value;
    }
}
