package com.stocknews.mutualfund;

import java.text.Normalizer;
import java.util.Locale;

/** The stable key of a mutual fund category: its group and name as one lower-case slug, such as "equity-flexi-cap". */
public final class CategoryKeys {
    /** What a key may look like; the app and folio-portfolio-api check the same pattern. */
    public static final String PATTERN = "[a-z0-9-]{1,120}";
    static final String OTHER_GROUP = "Other";

    private CategoryKeys() {
    }

    public static String keyOf(String group, String name) {
        return slug(groupOf(group) + " " + nameOf(group, name));
    }

    /** A fund without a group is put under Other. */
    public static String groupOf(String group) {
        return group == null || group.isBlank() ? OTHER_GROUP : group.trim();
    }

    /** A fund without a category is put under its group's name. */
    public static String nameOf(String group, String name) {
        return name == null || name.isBlank() ? groupOf(group) : name.trim();
    }

    static String slug(String text) {
        String plain = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String slug = plain.toLowerCase(Locale.ROOT).replace("&", " and ").replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+)|(-+$)", "");
        return slug.length() > 120 ? slug.substring(0, 120) : slug;
    }
}
