package com.example.officeformatter.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recognises the paragraph that designates an appendix ("ПРИЛОЖЕНИЕ А"). Shared by AppendicesStep, which
 * gives the designations their letters, and FiguresStep, which needs to know which appendix a figure
 * is in, whether or not AppendicesStep has run.
 */
public final class Appendices {

    /**
     * The word, then optionally an old designation: one letter or one/two digits, optional
     * full stop. The negative lookaheads keep "Приложения" and "Приложение содержит" out.
     */
    private static final Pattern DESIGNATION = Pattern.compile(
            "^\\s*приложение(?![\\p{L}\\p{N}])(?:[\\s\\u00A0]+(?:\\p{L}|\\d{1,2})(?![\\p{L}\\p{N}])\\.?)?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private Appendices() {
    }

    /** A matcher positioned on the word and its old designation, or null if the text does not begin with them. */
    public static Matcher designation(String text) {
        Matcher m = DESIGNATION.matcher(text);
        return m.lookingAt() ? m : null;
    }

    /**
     * The paragraph is short, in a body style or already a structural heading, begins with the word,
     * and is either written in capitals ("ПРИЛОЖЕНИЕ ...") or formatted like a structural heading.
     */
    public static boolean isDesignation(Paragraph p, TitlePage titlePage) throws Exception {
        String style = p.styleName();
        if (!StyleNames.isBodyStyle(style) && !StyleNames.PARA_STRUCTURAL.equals(style)) {
            return false; // contents entries, headings, list items ...
        }
        String text = p.text().trim();
        if (p.isInList() || text.isEmpty() || text.length() > StructuralHeadings.MAX_LENGTH
                || titlePage.contains(p.range()) || designation(text) == null) {
            return false;
        }
        return text.startsWith("ПРИЛОЖЕНИЕ") || StructuralHeadings.isStructural(p, titlePage);
    }
}
