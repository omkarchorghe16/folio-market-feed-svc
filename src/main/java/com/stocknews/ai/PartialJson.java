package com.stocknews.ai;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

/** Makes valid JSON of an answer that is still being written. */
public final class PartialJson {
    private PartialJson() {
    }

    /**
     * The values written completely so far, with the open objects and lists closed. A value under way is left out.
     * Empty while no value is complete.
     */
    public static Optional<String> complete(String text) {
        Deque<Character> closers = new ArrayDeque<>();
        boolean inString = false;
        boolean escaped = false;
        int end = -1;
        String open = "";
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (inString) {
                inString = escaped || character != '"';
                escaped = !escaped && character == '\\';
                continue;
            }
            switch (character) {
                case '"' -> inString = true;
                // Everything before a comma is complete.
                case ',' -> {
                    end = index;
                    open = join(closers);
                }
                case '{', '[' -> closers.push(character == '{' ? '}' : ']');
                case '}', ']' -> {
                    closers.poll();
                    end = index + 1;
                    open = join(closers);
                }
                default -> {
                }
            }
        }
        return end < 0 ? Optional.empty() : Optional.of(text.substring(0, end) + open);
    }

    private static String join(Deque<Character> closers) {
        StringBuilder text = new StringBuilder(closers.size());
        closers.forEach(text::append);
        return text.toString();
    }
}
