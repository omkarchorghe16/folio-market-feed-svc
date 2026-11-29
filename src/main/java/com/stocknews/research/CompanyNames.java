package com.stocknews.research;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Compares two ways of writing a company's name. */
final class CompanyNames {
    /** Words that say what kind of company or security it is, not which one. */
    private static final Set<String> GENERIC_WORDS = Set.of("the", "of", "and", "inc", "incorporated", "corp",
            "corporation", "co", "company", "ltd", "limited", "plc", "llc", "lp", "sa", "se", "nv", "ag", "holding",
            "holdings", "group", "common", "ordinary", "stock", "share", "shares", "class", "a", "b", "c",
            "american", "depositary", "receipt", "receipts", "ads", "adr", "new", "com");
    /** Words left out of initials; others such as "corporation" count, as in IRCTC. */
    private static final Set<String> WORDS_WITHOUT_INITIAL =
            Set.of("the", "of", "and", "limited", "ltd", "inc", "plc");
    /** Shorter beginnings are too likely to be shared by different companies. */
    private static final int MINIMUM_PREFIX_LENGTH = 4;
    private static final int MINIMUM_INITIALS_LENGTH = 2;

    private CompanyNames() {
    }

    /**
     * True when every distinctive word of the shorter name is in the longer one, when one name written without spaces
     * begins the other, or when one is the other's initials (TCS for Tata Consultancy Services).
     */
    static boolean areSame(String written, String listed) {
        List<String> first = words(written);
        List<String> second = words(listed);
        if (first.isEmpty() || second.isEmpty()) {
            return false;
        }
        List<String> shorter = first.size() <= second.size() ? first : second;
        List<String> longer = shorter == first ? second : first;
        if (longer.containsAll(shorter)) {
            return true;
        }
        String firstJoined = String.join("", first);
        String secondJoined = String.join("", second);
        String shorterJoined = firstJoined.length() <= secondJoined.length() ? firstJoined : secondJoined;
        String longerJoined = shorterJoined.equals(firstJoined) ? secondJoined : firstJoined;
        if (shorterJoined.length() >= MINIMUM_PREFIX_LENGTH && longerJoined.startsWith(shorterJoined)) {
            return true;
        }
        return isInitials(firstJoined, second) || isInitials(secondJoined, first)
                || isInitials(firstJoined, words(listed, WORDS_WITHOUT_INITIAL))
                || isInitials(secondJoined, words(written, WORDS_WITHOUT_INITIAL));
    }

    private static boolean isInitials(String text, List<String> words) {
        String initials = words.stream().map(word -> word.substring(0, 1)).collect(Collectors.joining());
        return text.length() >= MINIMUM_INITIALS_LENGTH && text.equals(initials);
    }

    /** Lower case, without accents, punctuation, text in brackets, the security type after " - " or generic words. */
    private static List<String> words(String name) {
        return words(name, GENERIC_WORDS);
    }

    private static List<String> words(String name, Set<String> leftOut) {
        if (name == null) {
            return List.of();
        }
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("\\([^)]*\\)", " ")
                .split(" - ", 2)[0]
                .toLowerCase(Locale.ROOT);
        return Arrays.stream(plain.split("[^a-z0-9]+"))
                .filter(word -> !word.isEmpty() && !leftOut.contains(word))
                .toList();
    }
}
