package com.example.officeformatter.util;

/** Turns a paragraph into main text: the "Body Text" style, with manual overrides cleared. */
public final class BodyText {

    private BodyText() {
    }

    /** Bold, italic and underline are kept (assigning a style would otherwise wipe them). */
    public static void apply(Paragraph p) throws Exception {
        // Imported documents often use a literal leading tab as a first-line indent. Body Text
        // supplies the same indent through ParaFirstLineIndent; keeping both makes the first line
        // appear to have an extra tab after formatting.
        String text = p.text();
        int leadingTabs = 0;
        while (leadingTabs < text.length() && text.charAt(leadingTabs) == '\t') {
            leadingTabs++;
        }
        if (leadingTabs > 0) {
            p.removeLeading(leadingTabs);
        }
        apply(p, DirectFormatting.BODY);
    }

    /**
     * The same, clearing only what the caller names. A list item passes
     * {@link DirectFormatting#LIST_ITEM}: its indent belongs to the numbering level, not to the
     * author, and clearing it flattens the list.
     */
    public static void apply(Paragraph p, String[] cleared) throws Exception {
        p.setStyleKeepingEmphasis(StyleNames.PARA_BODY);
        p.resetDirectFormatting(cleared);
    }
}
