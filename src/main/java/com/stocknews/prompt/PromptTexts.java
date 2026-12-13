package com.stocknews.prompt;

/** The prompt text the analyses use now. */
@FunctionalInterface
public interface PromptTexts {
    String text(PromptKey key);
}
