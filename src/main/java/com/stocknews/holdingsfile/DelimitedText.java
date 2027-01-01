package com.stocknews.holdingsfile;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Reads the cells of a CSV file, whatever it separates them with. */
final class DelimitedText {
    private static final char[] SEPARATORS = {',', ';', '\t', '|'};
    private static final int LINES_TO_LOOK_AT = 30;
    private static final String BYTE_ORDER_MARK = "\uFEFF";

    private DelimitedText() {
    }

    static List<List<String>> read(byte[] file, int maxRows) {
        String text = decode(file);
        char separator = separatorOf(text);
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length() && rows.size() < maxRows; i++) {
            char letter = text.charAt(i);
            if (quoted) {
                if (letter != '"') {
                    cell.append(letter == '\n' || letter == '\r' ? ' ' : letter);
                } else if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else {
                    quoted = false;
                }
            } else if (letter == '"' && cell.toString().isBlank()) {
                quoted = true;
            } else if (letter == separator) {
                row.add(take(cell));
            } else if (letter == '\n') {
                row.add(take(cell));
                rows.add(row);
                row = new ArrayList<>();
            } else {
                cell.append(letter);
            }
        }
        if (!cell.isEmpty() || !row.isEmpty()) {
            row.add(take(cell));
            rows.add(row);
        }
        return rows;
    }

    private static String take(StringBuilder cell) {
        String value = cell.toString().strip();
        cell.setLength(0);
        return value;
    }

    /** UTF-8, or what older programs on Windows write. */
    private static String decode(byte[] file) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file)).toString();
        } catch (CharacterCodingException notUtf8) {
            text = new String(file, Charset.forName("windows-1252"));
        }
        return text.startsWith(BYTE_ORDER_MARK) ? text.substring(1) : text;
    }

    private static char separatorOf(String text) {
        String start = String.join("\n", text.lines().limit(LINES_TO_LOOK_AT).toList());
        char best = SEPARATORS[0];
        long most = 0;
        for (char separator : SEPARATORS) {
            long count = start.chars().filter(letter -> letter == separator).count();
            if (count > most) {
                best = separator;
                most = count;
            }
        }
        return best;
    }
}
