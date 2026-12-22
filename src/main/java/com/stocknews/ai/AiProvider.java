package com.stocknews.ai;

/** An AI service that writes analyses, in the order they are tried when the user names none. Claude is paid and for admins only. */
public enum AiProvider {
    GEMINI("Gemini", false),
    GROQ("Groq", false),
    CLAUDE("Claude", true);

    private final String displayName;
    private final boolean paid;

    AiProvider(String displayName, boolean paid) {
        this.displayName = displayName;
        this.paid = paid;
    }

    /** The name in messages and on screen. */
    public String displayName() {
        return displayName;
    }

    /** True when each request costs money (the free providers have a quota instead). */
    public boolean isPaid() {
        return paid;
    }
}
