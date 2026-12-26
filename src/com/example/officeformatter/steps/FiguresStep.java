package com.example.officeformatter.steps;

import com.example.officeformatter.FormattingContext;
import com.example.officeformatter.FormattingStep;
import com.example.officeformatter.util.Appendices;
import com.example.officeformatter.util.DirectFormatting;
import com.example.officeformatter.util.Figures;
import com.example.officeformatter.util.Paragraph;
import com.example.officeformatter.util.RussianAlphabet;
import com.example.officeformatter.util.StyleNames;
import com.example.officeformatter.util.Styles;
import com.example.officeformatter.util.TitlePage;
import com.example.officeformatter.util.Typography;
import com.sun.star.awt.FontSlant;
import com.sun.star.awt.FontWeight;
import com.sun.star.beans.XPropertySet;
import com.sun.star.beans.XPropertyState;
import com.sun.star.style.BreakType;
import com.sun.star.style.LineSpacing;
import com.sun.star.style.LineSpacingMode;
import com.sun.star.style.ParagraphAdjust;
import com.sun.star.text.ControlCharacter;
import com.sun.star.text.TextContentAnchorType;
import com.sun.star.text.XText;
import com.sun.star.text.XTextCursor;
import com.sun.star.text.XTextDocument;
import com.sun.star.uno.UnoRuntime;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Requirement 10: figures.
 *
 * For every picture of the document (a "figure paragraph" is a paragraph holding pictures and no
 * text):
 *  - the picture stays anchored as a character in its paragraph; the paragraph is centred and kept
 *    with the next one, so the picture and its caption are never separated by a page break;
 *  - the caption is the paragraph directly below, if it begins with "Рисунок" or "Рис."; if there
 *    is none, a paragraph "Рисунок N — " with an empty title is inserted for you to fill in;
 *  - a caption is rewritten as "Рисунок N — Название": "Рис." becomes "Рисунок", a hyphen or short
 *    dash becomes an em dash, the final full stop goes. It gets the style "Illustration" (the one
 *    LibreOffice itself uses for captions): centred, single line spacing;
 *  - figures are numbered through the document in the order they appear; in an appendix the
 *    number carries the designation of the appendix and starts again: "Рисунок А.1", "Рисунок А.2";
 *  - every reference to a figure in the text ("рисунок 3", "рис. А.2", "рисунке 5") is marked
 *    with the character style "Ссылка на рисунок" (yellow highlight), so that you can check it
 *    against the new numbers. Marks from an earlier run are removed first. The references are
 *    only marked; their numbers are not changed.
 *
 * Details:
 *  - not touched: pictures in tables, frames, headers, footers and footnotes; pictures anchored
 *    to a page or a frame; pictures on the title page; a picture inside a line of text (its
 *    paragraph has text); pictures in lists;
 *  - several pictures in one paragraph share one caption;
 *  - a caption may be written "Рисунок 1 — Название", "Рис. 1 - Название", "Рисунок 1. Название"
 *    or "Рисунок 1 Название": the number is always replaced;
 *  - the appendix a figure belongs to is found as AppendicesStep finds it, so the result does not depend
 *    on whether AppendicesStep has run;
 *  - captions of one line or several get single spacing (a one-line caption looks the same).
 */
public final class FiguresStep implements FormattingStep {

    private static final int YELLOW = 0xFFFF00;
    private static final String EM_DASH = "\u2014";
    private static final String[] FLOATING_LAYOUT_PROPERTIES = {
            "Surround", "HoriOrient", "HoriOrientRelation", "VertOrient", "VertOrientRelation"
    };

    /** "Рисунок" or "Рис." at the start, not part of a longer word ("Рисунки"). */
    private static final Pattern CAPTION_START = Pattern.compile(
            "^\\s*(?:Рисунок|Рис\\.)(?![\\p{L}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** After the word: an optional number such as 3, 1.2, А.2. */
    private static final Pattern CAPTION_NUMBER = Pattern.compile(
            "^[\\s\\u00A0]*(?:№[\\s\\u00A0]*)?(?:\\p{Lu}\\.\\d+(?:\\.\\d+)*|\\d+(?:\\.\\d+)*)?");
    /** After the number: an optional full stop or colon, then an optional hyphen or dash. */
    private static final Pattern CAPTION_SEPARATOR = Pattern.compile(
            "^[\\s\\u00A0]*[.:]?[\\s\\u00A0]*(?:[-\\u2010-\\u2015\\u2212][\\s\\u00A0]*)?");
    /** "рисунок 3", "рисунке А.2", "рис. 5": the word in any case form, and a figure number. */
    private static final Pattern REFERENCE = Pattern.compile(
            "(?<![\\p{L}\\p{N}])(?:рис(?:унок|унка|унку|унком|унке|унки|унков|ункам|унками|унках)|рис\\.)"
                    + "[\\s\\u00A0]*(?:№[\\s\\u00A0]*)?(?:\\p{Lu}\\.\\d+(?:\\.\\d+)*|\\d+(?:\\.\\d+)*)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** One figure paragraph, with the number it gets. */
    private static final class Entry {
        final int index;
        final String label;
        final List<XPropertySet> pictures;

        Entry(int index, String label, List<XPropertySet> pictures) {
            this.index = index;
            this.label = label;
            this.pictures = pictures;
        }
    }

    @Override
    public String titleKey() {
        return "step.figures";
    }

    @Override
    public void apply(FormattingContext ctx) throws Exception {
        XTextDocument doc = ctx.document();
        TitlePage titlePage = ctx.titlePage();

        configureCaptionStyle(Styles.getOrCreateParagraphStyle(doc, StyleNames.PARA_FIGURE_CAPTION, "Caption"));
        configureReferenceStyle(Styles.getOrCreateCharacterStyle(doc, StyleNames.CHAR_FIGURE_REFERENCE));

        List<Paragraph> sequence = Paragraph.topLevelSequence(doc);
        Map<Integer, List<XPropertySet>> picturesByParagraph = Figures.byParagraph(doc, sequence);
        List<Entry> entries = number(sequence, picturesByParagraph, titlePage);

        // From the end of the document to the start: inserting a caption shifts what comes after
        // it, and the indices of the paragraphs before it stay valid.
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry entry = entries.get(i);
            Paragraph figure = sequence.get(entry.index);
            XText text = figure.range().getText();
            // A cursor at the start of the figure paragraph stays with its first half, however the
            // paragraph is split; the Paragraph handle does not (it follows the second half).
            XTextCursor atFigure = text.createTextCursorByRange(figure.range().getStart());

            Paragraph caption = captionAfter(sequence, entry.index, picturesByParagraph);
            if (caption != null) {
                rewriteCaption(caption, entry.label);
            } else {
                insertPlaceholder(figure, entry.pictures, entry.label);
            }
            formatFigure(entry.pictures, UnoRuntime.queryInterface(XPropertySet.class, atFigure));
        }

        markReferences(doc);
    }

    /** Walks the document in order and gives each figure paragraph its number. */
    private List<Entry> number(List<Paragraph> sequence, Map<Integer, List<XPropertySet>> pictures,
            TitlePage titlePage) throws Exception {
        List<Entry> entries = new ArrayList<Entry>();
        String appendix = null;     // designation of the appendix we are in, null in the main part
        int appendices = 0;
        int count = 0;              // figures so far in the main part, or in the current appendix

        for (int i = 0; i < sequence.size(); i++) {
            Paragraph p = sequence.get(i);
            if (p == null) {
                continue;
            }
            if (Appendices.isDesignation(p, titlePage)) {
                appendix = RussianAlphabet.appendixDesignation(appendices++);
                count = 0;
                continue;
            }
            List<XPropertySet> found = pictures.get(i);
            if (found == null || !isFigureParagraph(p, titlePage)) {
                continue;
            }
            count++;
            entries.add(new Entry(i, appendix == null ? String.valueOf(count) : appendix + "." + count, found));
        }
        return entries;
    }

    /** Pictures and nothing else, outside lists and the title page. */
    private boolean isFigureParagraph(Paragraph p, TitlePage titlePage) throws Exception {
        return p.text().trim().isEmpty() && !p.isInList() && !titlePage.contains(p.range());
    }

    /**
     * The caption below the figure, skipping only empty, unnumbered paragraphs between the two.
     * Those paragraphs are removed by joining them into the figure paragraph, leaving the caption
     * itself (and its formatting) untouched. A table, a list item, a page/column break, a picture,
     * or any paragraph with text stops the search.
     */
    private Paragraph captionAfter(List<Paragraph> sequence, int figureIndex,
            Map<Integer, List<XPropertySet>> pictures) throws Exception {
        int captionIndex = figureIndex + 1;
        while (captionIndex < sequence.size()
                && isEmptyCaptionGap(sequence.get(captionIndex), captionIndex, pictures)) {
            captionIndex++;
        }
        if (captionIndex >= sequence.size()) {
            return null;
        }
        Paragraph caption = sequence.get(captionIndex); // null for a table
        if (caption == null || !CAPTION_START.matcher(caption.text()).find()) {
            return null;
        }
        if (captionIndex == figureIndex + 1) {
            return caption;
        }

        // Keep the caption's own paragraph and properties: remove each separator before a blank
        // paragraph, from the caption backwards, so the blanks fold into the figure paragraph.
        for (int i = captionIndex - 1; i > figureIndex; i--) {
            removeParagraphBreakBefore(sequence.get(i));
        }
        return caption;
    }

    private boolean isEmptyCaptionGap(Paragraph paragraph, int index,
            Map<Integer, List<XPropertySet>> pictures) throws Exception {
        if (paragraph == null || !paragraph.text().trim().isEmpty() || pictures.containsKey(index)
                || paragraph.isInList()) {
            return false;
        }
        try {
            Object breakType = paragraph.own().getPropertyValue("BreakType");
            if (breakType instanceof com.sun.star.uno.Enum) {
                return ((com.sun.star.uno.Enum) breakType).getValue() == BreakType.NONE.getValue();
            }
            if (breakType instanceof Number) {
                return ((Number) breakType).intValue() == BreakType.NONE.getValue();
            }
            return BreakType.NONE.equals(breakType);
        } catch (Exception unavailable) {
            // If Writer cannot tell us whether this paragraph carries a page or column break,
            // leave it alone rather than risk changing the document's pagination.
            return false;
        }
    }

    /** Removes the paragraph break immediately before a known empty paragraph. */
    private void removeParagraphBreakBefore(Paragraph paragraph) throws Exception {
        XTextCursor atStart = paragraph.range().getText().createTextCursorByRange(paragraph.range().getStart());
        if (!atStart.goLeft((short) 1, true)) {
            throw new IllegalStateException("FiguresStep: could not remove an empty paragraph before a figure caption");
        }
        atStart.setString("");
    }

    /** Keeps the pictures inline in the figure paragraph, centres it, and keeps it with its caption. */
    private void formatFigure(List<XPropertySet> pictures, XPropertySet figureParagraph) throws Exception {
        for (XPropertySet picture : pictures) {
            anchorAsCharacter(picture);
        }
        // An as-character picture follows the paragraph's alignment instead of a floating
        // position on the page; a figure paragraph holds only its picture(s), so centring it centres them.
        figureParagraph.setPropertyValue("ParaAdjust", ParagraphAdjust.CENTER);
        // In the UNO API "ParaKeepTogether" is "keep with next paragraph".
        figureParagraph.setPropertyValue("ParaKeepTogether", Boolean.TRUE);
    }

    /** Leaves a picture inline, clearing old floating-position properties only when needed. */
    private void anchorAsCharacter(XPropertySet picture) throws Exception {
        Object anchorType = picture.getPropertyValue("AnchorType");
        boolean wasCharacter = (anchorType instanceof com.sun.star.uno.Enum
                && ((com.sun.star.uno.Enum) anchorType).getValue()
                        == TextContentAnchorType.AS_CHARACTER_value)
                || (anchorType instanceof Number
                        && ((Number) anchorType).intValue() == TextContentAnchorType.AS_CHARACTER_value);
        picture.setPropertyValue("AnchorType", TextContentAnchorType.AS_CHARACTER);
        if (!wasCharacter) {
            resetFloatingLayout(picture);
        }
    }

    /** Clears only the floating-image properties this step used to set for paragraph anchors. */
    private void resetFloatingLayout(XPropertySet picture) {
        XPropertyState state = UnoRuntime.queryInterface(XPropertyState.class, picture);
        if (state == null) {
            return;
        }
        for (String property : FLOATING_LAYOUT_PROPERTIES) {
            try {
                state.setPropertyToDefault(property);
            } catch (Exception unsupported) {
                // Older document producers may not expose every positioning property as direct.
            }
        }
    }

    /**
     * "Рисунок N — " with an empty title, in a new paragraph below the figure.
     *
     * The paragraph is split at its end. Pictures anchored to a paragraph move to the second half
     * of a split paragraph, which would be the caption; pictures anchored as characters stay in
     * the first half. So they are made characters for the split and stay inline after it.
     */
    private void insertPlaceholder(Paragraph figure, List<XPropertySet> pictures, String label) throws Exception {
        for (XPropertySet picture : pictures) {
            anchorAsCharacter(picture);
        }
        XText text = figure.range().getText();
        XTextCursor cursor = text.createTextCursorByRange(figure.range().getEnd());
        text.insertControlCharacter(cursor, ControlCharacter.PARAGRAPH_BREAK, false);
        text.insertString(cursor, prefix(label), false);
        // The new paragraph copies the figure paragraph; the style clears most of that, and the
        // caption is not kept with what follows it.
        XPropertySet placeholder = UnoRuntime.queryInterface(XPropertySet.class, cursor);
        placeholder.setPropertyValue("ParaStyleName", StyleNames.PARA_FIGURE_CAPTION);
        placeholder.setPropertyValue("ParaKeepTogether", Boolean.FALSE);
    }

    private void rewriteCaption(Paragraph caption, String label) throws Exception {
        String text = caption.text();
        Matcher word = CAPTION_START.matcher(text);
        if (!word.find()) {
            return;
        }
        int consumed = word.end();
        Matcher number = CAPTION_NUMBER.matcher(text.substring(consumed));
        number.find();
        consumed += number.end();
        Matcher separator = CAPTION_SEPARATOR.matcher(text.substring(consumed));
        separator.find();
        consumed += separator.end();

        String newPrefix = prefix(label);
        if (!text.startsWith(newPrefix)) {
            caption.replaceLeading(consumed, newPrefix);
        }
        caption.stripTrailingPeriod();
        caption.setStyleKeepingEmphasis(StyleNames.PARA_FIGURE_CAPTION);
        caption.resetDirectFormatting(DirectFormatting.BODY);
    }

    private static String prefix(String label) {
        return "Рисунок " + label + " " + EM_DASH + " ";
    }

    private static LineSpacing singleLineSpacing() {
        LineSpacing single = new LineSpacing();
        single.Mode = LineSpacingMode.PROP;
        single.Height = 100;
        return single;
    }

    private void configureCaptionStyle(XPropertySet style) throws Exception {
        Typography.applyBaseFont(style);
        // "Illustration" comes italic from LibreOffice; GOST captions are upright and not bold.
        for (String suffix : new String[] { "", "Asian", "Complex" }) {
            style.setPropertyValue("CharPosture" + suffix, FontSlant.NONE);
            style.setPropertyValue("CharWeight" + suffix, FontWeight.NORMAL);
        }

        style.setPropertyValue("ParaLineSpacing", singleLineSpacing());

        style.setPropertyValue("ParaAdjust", ParagraphAdjust.CENTER);
        style.setPropertyValue("ParaFirstLineIndent", 0);
        style.setPropertyValue("ParaLeftMargin", 0);
        style.setPropertyValue("ParaRightMargin", 0);
        style.setPropertyValue("ParaIsHyphenation", Boolean.FALSE);
    }

    private void configureReferenceStyle(XPropertySet style) throws Exception {
        style.setPropertyValue("CharBackColor", Integer.valueOf(YELLOW));
        style.setPropertyValue("CharBackTransparent", Boolean.FALSE);
    }

    /** Highlights each "рисунок N" in the running text; removes the marks of an earlier run first. */
    private void markReferences(XTextDocument doc) throws Exception {
        for (Paragraph p : Paragraph.topLevel(doc)) {
            String style = p.styleName();
            if (style.startsWith("Contents") || StyleNames.PARA_FIGURE_CAPTION.equals(style)) {
                continue;
            }
            p.clearCharacterStyle(StyleNames.CHAR_FIGURE_REFERENCE);

            String text = p.text();
            if (CAPTION_START.matcher(text).find()) {
                continue; // a caption defines a figure, it does not refer to one
            }
            Matcher m = REFERENCE.matcher(text);
            while (m.find()) {
                p.applyCharacterStyle(m.start(), m.end() - m.start(), m.group(), StyleNames.CHAR_FIGURE_REFERENCE);
            }
        }
    }
}
