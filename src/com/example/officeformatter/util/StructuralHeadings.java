package com.example.officeformatter.util;

/**
 * Recognises headings of structural elements (INTRODUCTION, CONCLUSION, REFERENCES, APPENDIX ...).
 * Used by StructuralHeadingsStep, SourcesStep, and AppendicesStep, which need to know where they are
 * whether or not StructuralHeadingsStep has already run.
 */
public final class StructuralHeadings {

    /** Longest text, in characters, that can still be a heading. */
    public static final int MAX_LENGTH = 120;

    private StructuralHeadings() {
    }

    /** True if the text holds only whitespace, including non-breaking and invisible spaces. */
    public static boolean isBlankText(String text) {
        return stripWhitespace(text).isEmpty();
    }

    /** Trims Unicode whitespace on both ends (String.trim does not remove non-breaking spaces). */
    private static String stripWhitespace(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        int start = 0;
        int end = text.length();
        while (start < end && isWhitespace(text.charAt(start))) {
            start++;
        }
        while (end > start && isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean isWhitespace(char character) {
        return Character.isWhitespace(character) || Character.isSpaceChar(character)
                || character == '\u200B' || character == '\u2060' || character == '\uFEFF';
    }

    /**
     * An unformatted paragraph that looks like one: in a body style (not in a list, not on the
     * title page), short, not starting with a number or a list label, not a table/figure caption,
     * and bold from its first character to its last.
     */
    public static boolean looksLikeOne(Paragraph p, TitlePage titlePage) throws Exception {
        if (!StyleNames.isBodyStyle(p.appliedStyle()) || p.isInList()) {
            return false;
        }
        String text = stripWhitespace(p.text());
        if (text.isEmpty() || text.length() > MAX_LENGTH) {
            return false;
        }
        if (p.hasLeadingNumber() || p.isCaptionLike()) {
            return false;
        }
        if (titlePage.contains(p.range())) {
            return false;
        }
        return p.isEntirelyBold();
    }

    /** Already in the structural-heading style, or not yet formatted but looks like one. */
    public static boolean isStructural(Paragraph p, TitlePage titlePage) throws Exception {
        String style = p.appliedStyle();
        if (StyleNames.PARA_STRUCTURAL.equals(style) || StyleNames.PARA_CONTENTS_HEADING.equals(style)) {
            return !isBlankText(p.text()) && !titlePage.contains(p.range());
        }
        return looksLikeOne(p, titlePage);
    }
}
