package com.stocknews.common.model;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The market value in rupees of every company listed in India, found by the company's name: a mutual fund's published portfolio
 * names companies and gives no symbol. Only the same name counts, so that no fund gets the size of another company.
 */
public record CompanyMarketCaps(Map<String, BigDecimal> rupeesByNameKey) {
    private static final Pattern PUNCTUATION = Pattern.compile("['’.]");
    private static final Pattern OTHER_CHARACTERS = Pattern.compile("[^a-z0-9]+");
    /** "The" in front, and the kind of company or security at the end ("Ltd", "Limited EQ", "Ltd Equity"). */
    private static final Pattern NOT_THE_NAME = Pattern.compile("^the |( (limited|ltd|equity|eq))+$");
    private static final Pattern SHORT_COMPANY = Pattern.compile("\\bco\\b");
    private static final Pattern SHORT_CORPORATION = Pattern.compile("\\bcorp\\b");

    /** Null when the company is not known or has no market value. */
    public BigDecimal findRupees(String companyName) {
        return companyName == null ? null : rupeesByNameKey.get(nameKey(companyName));
    }

    /** The same for the different ways a name is written, such as "L&T Finance Ltd." and "L & T FINANCE LIMITED". */
    public static String nameKey(String companyName) {
        String key = companyName.toLowerCase(Locale.ROOT).replace("&", " and ");
        key = PUNCTUATION.matcher(key).replaceAll("");
        key = OTHER_CHARACTERS.matcher(key).replaceAll(" ").trim();
        key = NOT_THE_NAME.matcher(key).replaceAll("");
        key = SHORT_COMPANY.matcher(key).replaceAll("company");
        return SHORT_CORPORATION.matcher(key).replaceAll("corporation");
    }
}
