package com.stocknews.holdingsfile;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Takes what identifies a person out of a file's text before an AI provider sees it: what stands above the table, columns and
 * lines about the account or its owner, and email addresses, tax IDs, phone and account numbers anywhere. It recognises
 * labels and forms, so a bare name or address in the middle of a PDF can stay; the page says so.
 */
final class PersonalDetails {
    private static final String REMOVED = "[removed]";
    private static final String OWNER = "client|customer|investor|account|a/c|(?:sole|first|second|joint) holder|holder|"
            + "nominee|guardian|father|mother|spouse|demat|dp|bo|ucc|user|login|pan|aadhaar|ssn|tax id|email|e-mail|phone|mobile|"
            + "telephone|contact|address|pin ?code|date of birth|dob|ifsc|advisor|relationship manager";
    /** A column that is about the person and not about a holding. */
    private static final Pattern PERSONAL_COLUMN = Pattern.compile("(?i)^\\W*(?:" + OWNER + "|city|state|zip|bank)\\b.*");
    /** A label with its value, up to the end of the line; the name of a security stays. */
    private static final Pattern LABELLED = Pattern.compile("(?i)\\b(?:(?:" + OWNER
            + ")(?: ?(?:id|no|number|name|code|type))?|(?<!scrip |security |company |stock )name)\\.?[ \\t]*[:#].*$");
    /** Only a line without numbers: Mrs Bectors Food is a company. */
    private static final Pattern TITLED_NAME = Pattern.compile("(?i)^\\W*(?:mr|mrs|ms|miss|shri|smt|kumari)\\b\\.?[ \\t](?!bector)[^\\d]*$");
    private static final List<Pattern> FORMS = List.of(
            Pattern.compile("[\\w.+-]{1,64}@[\\w-]{1,63}(?:\\.[\\w-]{1,63}){1,5}"),
            // PAN of India, and a social security number of the US.
            Pattern.compile("(?i)\\b[A-Z]{5}\\d{4}[A-Z]\\b"),
            Pattern.compile("\\b\\d{3}-\\d{2}-\\d{4}\\b"),
            Pattern.compile("\\(\\d{3}\\) ?\\d{3}-\\d{4}\\b"),
            Pattern.compile("\\b\\d{3}-\\d{3}-\\d{4}\\b"),
            Pattern.compile("\\+91[ -]?\\d{5}[ -]?\\d{5}\\b"),
            // Masked and plain account numbers; an amount has a decimal point or separators.
            Pattern.compile("(?i)(?:\\bX{2,}|\\*{2,})-?\\d{2,}\\b"),
            Pattern.compile("(?<![\\d.,])\\d{9,18}(?!\\d|[.,]\\d)"));
    /** Headings that only a table of holdings has; two in one row make that row the heading. */
    private static final Pattern HOLDING_HEADING = Pattern.compile("(?i).*\\b(?:symbol|ticker|isin|cusip|instrument|scrip|stock|"
            + "security|company|quantity|qty|shares|units|avg|average|price|ltp|cost|value|invested)\\b.*");

    private PersonalDetails() {
    }

    /**
     * @param ownNames the person's own full names, taken out wherever they stand
     * @return the rows of the table without what is above its headings and without personal columns, one line per row
     */
    static String clean(List<List<String>> table, List<String> ownNames) {
        int heading = headingRow(table);
        List<Integer> hidden = new ArrayList<>();
        if (heading >= 0) {
            List<String> titles = table.get(heading);
            for (int column = 0; column < titles.size(); column++) {
                if (PERSONAL_COLUMN.matcher(titles.get(column)).matches()) {
                    hidden.add(column);
                }
            }
        }
        StringBuilder text = new StringBuilder();
        for (List<String> row : table.subList(Math.max(heading, 0), table.size())) {
            List<String> kept = new ArrayList<>();
            for (int column = 0; column < row.size(); column++) {
                if (!hidden.contains(column)) {
                    kept.add(row.get(column));
                }
            }
            text.append(String.join("\t", kept)).append('\n');
        }
        return clean(text.toString(), ownNames);
    }

    static String clean(String text, List<String> ownNames) {
        StringBuilder cleaned = new StringBuilder();
        text.lines().forEach(line -> {
            String kept = TITLED_NAME.matcher(line).replaceFirst(REMOVED);
            kept = LABELLED.matcher(kept).replaceFirst(REMOVED);
            for (Pattern form : FORMS) {
                kept = form.matcher(kept).replaceAll(REMOVED);
            }
            for (String name : ownNames) {
                kept = withoutName(kept, name);
            }
            if (!kept.isBlank()) {
                cleaned.append(kept.stripTrailing()).append('\n');
            }
        });
        return cleaned.toString();
    }

    /** First and last name in either order, with anything short such as a middle initial between them. One word alone could be a company's. */
    private static String withoutName(String line, String fullName) {
        String[] words = fullName.trim().split("\\s+");
        if (words.length < 2) {
            return line;
        }
        String first = Pattern.quote(words[0]);
        String last = Pattern.quote(words[words.length - 1]);
        Pattern name = Pattern.compile("(?iu)\\b(?:" + first + "\\b.{1,20}?\\b" + last + "|" + last + "\\b.{1,20}?\\b" + first + ")\\b");
        return name.matcher(line).replaceAll(Matcher.quoteReplacement(REMOVED));
    }

    /** -1 when no row looks like the headings of holdings. */
    private static int headingRow(List<List<String>> table) {
        for (int row = 0; row < table.size(); row++) {
            long headings = table.get(row).stream()
                    .filter(cell -> cell.length() < 40 && HOLDING_HEADING.matcher(cell).matches())
                    .count();
            if (headings >= 2) {
                return row;
            }
        }
        return -1;
    }
}
