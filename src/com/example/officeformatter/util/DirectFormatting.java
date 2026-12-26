package com.example.officeformatter.util;

/** Which manual formatting each kind of paragraph has cleared (see Paragraph.resetDirectFormatting). */
public final class DirectFormatting {

    /**
     * Body text: font, size, colour, indents, before/after spacing, line spacing and alignment,
     * because a manual override of any of these defeats the style.
     */
    public static final String[] BODY = {
            "CharFontName", "CharFontNameAsian", "CharFontNameComplex",
            "CharHeight", "CharHeightAsian", "CharHeightComplex",
            "CharColor",
            "ParaLeftMargin", "ParaRightMargin", "ParaFirstLineIndent",
            "ParaTopMargin", "ParaBottomMargin",
            "ParaLineSpacing", "ParaAdjust"
    };

    /**
     * A list item: the font of the body text, but not the indents.
     *
     * The indent of a list item is not manual formatting to be cleared — it is what the numbering
     * definition says for that item's level, and what makes a sub-list a sub-list. Clearing it puts
     * every level at the margin and a list numbered "1., 2." under "б)" looks exactly like a
     * first-level list. Alignment and line spacing stay cleared: they are overrides that defeat the
     * style, and the level does not set them.
     */
    public static final String[] LIST_ITEM = {
            "CharFontName", "CharFontNameAsian", "CharFontNameComplex",
            "CharHeight", "CharHeightAsian", "CharHeightComplex",
            "CharColor",
            "ParaLineSpacing", "ParaAdjust"
    };

    /** Headings: the style decides everything, so underline and capitals are cleared as well. */
    public static final String[] HEADING = {
            "CharUnderline", "CharCaseMap",
            "CharFontName", "CharFontNameAsian", "CharFontNameComplex",
            "CharHeight", "CharHeightAsian", "CharHeightComplex",
            "CharColor",
            "ParaAdjust", "ParaLeftMargin", "ParaRightMargin", "ParaFirstLineIndent"
    };

    /**
     * A title line: paragraph indents and before/after spacing come from its style; the emphasis
     * the author gave the name stays. The font, size, colour and mode-specific keep-with-next come
     * from the title style, so a direct keep value from an earlier run is cleared.
     */
    public static final String[] TITLE = {
            "CharUnderline", "CharCaseMap",
            "CharFontName", "CharFontNameAsian", "CharFontNameComplex",
            "CharHeight", "CharHeightAsian", "CharHeightComplex",
            "CharColor",
            "ParaAdjust", "ParaLeftMargin", "ParaRightMargin", "ParaFirstLineIndent",
            "ParaTopMargin", "ParaBottomMargin", "ParaKeepTogether",
            "CharBackColor", "CharBackTransparent"
    };

    /**
     * Listings: every manual attribute of the paragraph and of the characters goes, so that a
     * line of code looks exactly as the style "Листинг" says: font, size, colour, emphasis,
     * highlighting, indents, spacing, alignment, hyphenation, breaks and tab stops.
     */
    public static final String[] LISTING = {
            "CharFontName", "CharFontNameAsian", "CharFontNameComplex",
            "CharHeight", "CharHeightAsian", "CharHeightComplex",
            "CharWeight", "CharWeightAsian", "CharWeightComplex",
            "CharPosture", "CharPostureAsian", "CharPostureComplex",
            "CharUnderline", "CharUnderlineColor", "CharUnderlineHasColor",
            "CharStrikeout", "CharCaseMap", "CharColor",
            "CharBackColor", "CharBackTransparent",
            "CharEscapement", "CharEscapementHeight",
            "CharKerning", "CharWordMode",
            "ParaAdjust", "ParaLastLineAdjust",
            "ParaLeftMargin", "ParaRightMargin", "ParaFirstLineIndent",
            "ParaTopMargin", "ParaBottomMargin",
            "ParaLineSpacing", "ParaIsHyphenation", "ParaKeepTogether", "ParaSplit",
            "BreakType", "ParaTabStops"
    };

    private DirectFormatting() {
    }
}
