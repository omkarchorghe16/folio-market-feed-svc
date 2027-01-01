package com.stocknews.holdingsfile;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * The kinds of file an import accepts; an administrator switches each on or off. The kind is read from the content, not from
 * the file's name. Phones and computers save a screenshot as PNG and a camera picture as JPEG, which tells those two apart.
 */
public enum HoldingsFileType {
    CSV("CSV"),
    EXCEL("Excel"),
    PDF("PDF"),
    SCREENSHOT("Screenshot"),
    PHOTO("Photo");

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G'};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] ZIP = {'P', 'K', 3, 4};
    /** The older Excel format, and an Excel file with a password. */
    private static final byte[] OLE = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0};
    private static final int SAMPLE = 4_000;

    private final String label;

    HoldingsFileType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Empty for a file that is none of them. */
    static Optional<HoldingsFileType> detect(byte[] file) {
        if (startsWith(file, "%PDF".getBytes(StandardCharsets.US_ASCII))) {
            return Optional.of(PDF);
        }
        if (startsWith(file, PNG) || isWebp(file)) {
            return Optional.of(SCREENSHOT);
        }
        if (startsWith(file, JPEG)) {
            return Optional.of(PHOTO);
        }
        if (startsWith(file, ZIP) || startsWith(file, OLE)) {
            return Optional.of(EXCEL);
        }
        return isText(file) ? Optional.of(CSV) : Optional.empty();
    }

    static boolean isWebp(byte[] file) {
        return file.length > 12 && startsWith(file, "RIFF".getBytes(StandardCharsets.US_ASCII))
                && "WEBP".equals(new String(file, 8, 4, StandardCharsets.US_ASCII));
    }

    /** Text has no control characters except line ends and tabs. A web page saved as a table is not accepted. */
    private static boolean isText(byte[] file) {
        for (int i = 0; i < Math.min(file.length, SAMPLE); i++) {
            int value = file[i] & 0xFF;
            if (value < 0x20 && value != '\n' && value != '\r' && value != '\t') {
                return false;
            }
        }
        String start = new String(file, 0, Math.min(file.length, SAMPLE), StandardCharsets.ISO_8859_1).stripLeading();
        return !start.isEmpty() && !start.startsWith("<");
    }

    private static boolean startsWith(byte[] file, byte[] start) {
        if (file.length < start.length) {
            return false;
        }
        for (int i = 0; i < start.length; i++) {
            if (file[i] != start[i]) {
                return false;
            }
        }
        return true;
    }
}
