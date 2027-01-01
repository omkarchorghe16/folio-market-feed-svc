package com.stocknews.ai;

/**
 * A picture or a PDF that goes along with a question.
 *
 * @param mimeType such as image/png or application/pdf
 * @param base64   the file itself
 */
public record AiAttachment(String mimeType, String base64) {
    public boolean isPdf() {
        return "application/pdf".equals(mimeType);
    }

    /** Without the content, which is personal. */
    @Override
    public String toString() {
        return "AiAttachment[" + mimeType + "]";
    }
}
