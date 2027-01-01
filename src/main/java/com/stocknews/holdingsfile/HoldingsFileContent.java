package com.stocknews.holdingsfile;

import com.stocknews.ai.AiAttachment;

/**
 * What the AI gets of a file: its text without personal details, or the file itself when it is a picture.
 *
 * @param text       null for a picture
 * @param attachment null for text
 * @param shortened  whether the text was longer than is sent
 */
record HoldingsFileContent(String text, AiAttachment attachment, boolean shortened) {
    static HoldingsFileContent ofText(String text, int limit) {
        boolean shortened = text.length() > limit;
        return new HoldingsFileContent(shortened ? text.substring(0, text.lastIndexOf('\n', limit) + 1) : text, null, shortened);
    }

    static HoldingsFileContent ofPicture(AiAttachment attachment) {
        return new HoldingsFileContent(null, attachment, false);
    }

    boolean isPicture() {
        return attachment != null;
    }
}
