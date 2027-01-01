package com.stocknews.marketdata.us.sec;

import java.util.Locale;
import java.util.regex.Pattern;

/** Compares the names of companies, which every fund and every list writes differently. */
final class UsCompanyNames {
    private static final Pattern IN_BRACKETS = Pattern.compile("\\(.*?\\)|/.*$");
    private static final Pattern PUNCTUATION = Pattern.compile("['’.]");
    private static final Pattern OTHER_CHARACTERS = Pattern.compile("[^a-z0-9]+");
    /** The ends that say what kind of company or share it is, not which one. */
    private static final Pattern ENDING = Pattern.compile(
            " (each representing .*|class [a-c]|cl [a-c]|common|capital|ordinary|stock|shares?|american depositary|american depository|sponsored"
                    + "|adr|ads|the|incorporated|inc|corporation|corp|company|co|limited|ltd|public limited company|plc|p l c|llc"
                    + "|nv|n v|sa|s a|spa|se|ag|aktiengesellschaft|aktiebolag|ab|oyj|kk|jsc|pao|holdings?|group)$");

    private UsCompanyNames() {
    }

    /** "Alphabet Inc. - Class A Common Stock" and "ALPHABET INC" give the same key. */
    static String key(String name) {
        String key = name.split(" - ")[0].toLowerCase(Locale.ROOT).replace("&", " and ");
        key = IN_BRACKETS.matcher(key).replaceAll(" ");
        key = PUNCTUATION.matcher(key).replaceAll("");
        key = OTHER_CHARACTERS.matcher(key).replaceAll(" ").trim();
        String before;
        do {
            before = key;
            key = ENDING.matcher(key).replaceFirst("");
        } while (!key.equals(before));
        return key.startsWith("the ") ? key.substring(4) : key;
    }
}
