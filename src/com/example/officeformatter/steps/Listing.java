package com.example.officeformatter.steps;

import com.example.officeformatter.util.Paragraph;
import com.sun.star.beans.XPropertySet;
import com.sun.star.text.XText;
import com.sun.star.text.XTextCopy;
import com.sun.star.text.XTextCursor;
import com.sun.star.text.XTextDocument;
import com.sun.star.text.XTextRange;
import com.sun.star.text.XTextTable;
import com.sun.star.uno.UnoRuntime;

import java.util.ArrayList;
import java.util.List;

/**
 * One listing: the single-cell table the code is written in, or the run of such tables that an
 * earlier run left in the document.
 *
 * A listing that runs over a page break is held in more than one table — one per page — and every
 * one of them is a listing table by the same rule. They are joined here into one listing: the run
 * of tables where each follows the previous one, either directly or with the "Продолжение
 * листинга N" line an earlier run put between them. That is the whole of the rule for recognising
 * the parts of one listing, and it is what lets the parts be merged back into one before the
 * document is laid out again.
 */
final class Listing {

    /** The tables of this listing, top to bottom. */
    final List<XTextTable> parts = new ArrayList<XTextTable>();
    /** The title above the listing, or null if it has none yet. */
    Paragraph title;
    /** Where the first and the last of its parts stand in the document's sequence of elements. */
    int firstIndex = -1;
    int lastIndex = -1;

    /** True if the listing is held in more than one table: the parts of an earlier run. */
    boolean isSplit() {
        return parts.size() > 1;
    }

    XTextTable firstPart() {
        return parts.get(0);
    }

    /** The text of the one cell of a part: the table must be a single cell to have one. */
    static XText textOf(XTextTable table) {
        return com.example.officeformatter.util.ListingTables.textOf(table);
    }

    /**
     * The whole text of the listing, part by part, with the paragraphs of each kept as they are:
     * the parts are joined by moving the text of the later ones into the first, so what the move
     * needs is the paragraphs in order.
     */
    List<Paragraph> allParagraphs(XTextDocument doc) throws Exception {
        List<Paragraph> lines = new ArrayList<Paragraph>();
        for (XTextTable part : parts) {
            lines.addAll(com.example.officeformatter.util.ListingTables.paragraphsOf(doc, part));
        }
        return lines;
    }

    /**
     * Appends the lines of {@code lines} to the end of {@code target}, as paragraphs, and returns a
     * cursor standing at the end of what was written.
     *
     * The lines are written as text, paragraph by paragraph: a line of code is a paragraph of the
     * cell, and what the author typed into the cell — an empty line of the code, a comment, a line
     * of prose — is text like any other. The character formatting inside a line is the style of the
     * listing either way, and the step puts the style on the paragraphs after the merge.
     *
     * A part to append to a listing that is written into begins on a line of its own: the line the
     * cursor stands at is the line the lines are written into, and the break that ends it is put in
     * before them. Every line after the first is turned into a paragraph of its own as it is
     * written, which is the only way the text of a cell grows.
     */
    static XTextCursor append(XText target, List<String> lines) throws Exception {
        return append(target, lines, false);
    }

    /** Appends to the one empty cell paragraph of a table just created by the pagination step. */
    static XTextCursor appendIntoFreshCell(XText target, List<String> lines) throws Exception {
        return append(target, lines, true);
    }

    /**
     * Copies the source text through Writer's text-copy API, then keeps only the moved tail. Writer
     * copies paragraph nodes without parsing and reinserting every character of every line. Other
     * producers need not expose XTextCopy: the caller retains the plain-string append fallback.
     *
     * The copy API copies a whole text, not a range. The source's first nonblank paragraph anchors
     * the copied sequence; a fresh cell may contribute one leading empty seed paragraph. Checking
     * that anchor and both ends of the requested tail lets us reject a producer with different copy
     * semantics before the source is changed. The tail is then trimmed with two range edits, keeping
     * leading empty lines exactly as the source wrote them and dropping only cell-end paragraphs.
     */
    static boolean copyRemainderIntoFreshCell(XText source, XText target,
            List<Paragraph> sourceLines, int splitAt, List<String> moved) throws Exception {
        if (source == null || target == null || sourceLines == null || moved == null
                || moved.isEmpty() || splitAt < 1 || splitAt + moved.size() > sourceLines.size()) {
            return false;
        }
        XTextCopy sourceCopy = UnoRuntime.queryInterface(XTextCopy.class, source);
        XTextCopy targetCopy = UnoRuntime.queryInterface(XTextCopy.class, target);
        if (sourceCopy == null || targetCopy == null) {
            return false;
        }
        try {
            targetCopy.copyText(sourceCopy);
            List<Paragraph> copied = paragraphsIn(target);
            int sourceCode = firstNonblank(sourceLines);
            int copiedCode = firstNonblank(copied);
            if (sourceCode < 0 || copiedCode < sourceCode
                    || !sourceLines.get(sourceCode).text().equals(copied.get(copiedCode).text())) {
                target.setString("");
                return false;
            }
            int sourceOffset = copiedCode - sourceCode;
            int firstMoved = sourceOffset + splitAt;
            int lastMoved = firstMoved + moved.size() - 1;
            if (sourceOffset > 1 || lastMoved >= copied.size()
                    || !moved.get(0).equals(copied.get(firstMoved).text())
                    || !moved.get(moved.size() - 1).equals(copied.get(lastMoved).text())) {
                target.setString("");
                return false;
            }

            XTextCursor tail = target.createTextCursorByRange(copied.get(lastMoved).range().getEnd());
            tail.gotoRange(target.getEnd(), true);
            if (!tail.isCollapsed()) {
                tail.setString("");
            }
            XTextCursor prefix = target.createTextCursor();
            prefix.gotoStart(false);
            prefix.gotoRange(copied.get(firstMoved).range().getStart(), true);
            if (!prefix.isCollapsed()) {
                prefix.setString("");
            }
            return true;
        } catch (Exception copyUnavailable) {
            // A producer may expose XTextCopy without supporting it for cell text. Clear any
            // partial copy before the caller falls back to the portable string-insertion path.
            target.setString("");
            return false;
        }
    }

    private static int firstNonblank(List<Paragraph> paragraphs) {
        for (int i = 0; i < paragraphs.size(); i++) {
            if (!blankLine(paragraphs.get(i).text())) {
                return i;
            }
        }
        return -1;
    }

    /** The {@code freshCell} path skips an enumeration whose answer is known by the caller. */
    private static XTextCursor append(XText target, List<String> lines, boolean freshCell)
            throws Exception {
        XTextCursor at = target.createTextCursor();
        at.gotoEnd(false);
        if (lines.isEmpty()) {
            return at;
        }
        // The cell ends in the empty paragraph a cell of Writer must have, and that paragraph is
        // the first line of what is written: an empty line of the code is written by leaving it
        // empty, and a line of code by putting the text in. A part that opens with an empty line
        // gets one empty line, not the empty paragraph of the cell and a break above it.
        //
        // A cell of a part always ends in that empty paragraph, since the lines before it were read
        // and the last of them ends the code of the cell: the first break is put in, and the line
        // goes below the code the cell holds. The question is asked of the cell rather than of the
        // cursor: a cursor at the end of an empty paragraph stands where the text ends whatever the
        // shape of the text, and a producer answers it the same way for both. A newly created table
        // is known to hold only the required empty paragraph, so its caller need not enumerate it.
        List<Paragraph> held = freshCell ? null : paragraphsIn(target);
        boolean cellHoldsCode = held != null
                && (held.size() > 1 || (held.size() == 1 && !held.get(0).text().isEmpty()));
        StringBuilder text = new StringBuilder();
        if (cellHoldsCode) {
            text.append('\r');
        }
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                text.append('\r'); // XSimpleText inserts CR as a paragraph break
            }
            text.append(lines.get(i));
        }
        if (text.length() > 0) {
            // One UNO write instead of a paragraph-break and a string insertion for every line.
            target.insertString(at, text.toString(), false);
        }
        return at;
    }

    /** The paragraphs a text holds, in the order they stand in it. */
    private static List<Paragraph> paragraphsIn(XText text) throws Exception {
        List<Paragraph> paragraphs = new ArrayList<Paragraph>();
        com.sun.star.container.XEnumerationAccess access =
                UnoRuntime.queryInterface(com.sun.star.container.XEnumerationAccess.class, text);
        if (access == null) {
            return paragraphs;
        }
        com.sun.star.container.XEnumeration enumeration = access.createEnumeration();
        while (enumeration.hasMoreElements()) {
            Object element = enumeration.nextElement();
            com.sun.star.lang.XServiceInfo info =
                    UnoRuntime.queryInterface(com.sun.star.lang.XServiceInfo.class, element);
            if (info == null || !info.supportsService("com.sun.star.text.Paragraph")) {
                continue;
            }
            paragraphs.add(Paragraph.inCell(element, null));
        }
        return paragraphs;
    }

    /** True if the cursor stands in a paragraph that holds nothing. */
    private static boolean isEmptyLine(XTextCursor at) {
        String text = at.getString();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!Character.isWhitespace(c) && c != '\u00A0' && c != '\u2007' && c != '\u202F') {
                return false;
            }
        }
        return true;
    }

    /** True if the line the cursor stands in holds nothing, and is the last line of the text. */
    private static boolean emptyLineAtEnd(XTextCursor at) throws Exception {
        XText text = at.getText();
        XTextCursor line = text.createTextCursorByRange(at);
        com.sun.star.text.XParagraphCursor paragraph =
                UnoRuntime.queryInterface(com.sun.star.text.XParagraphCursor.class, line);
        if (paragraph == null) {
            return false;
        }
        paragraph.gotoStartOfParagraph(false);
        paragraph.gotoEndOfParagraph(true);
        // compareRegionEnds answers 1 when its first range ends before its second one and -1 when
        // it ends behind it (see XTextRangeCompare): a line the text goes on below ends before the
        // end of the text. The sign of the producer is not what the question rests on — asking it
        // both ways round says whether the two ranges end at the same place — but a line that ends
        // where the text ends is the last one, and the empty paragraph a cell keeps is the place
        // the next part of a listing is written into, not a line of the code before it.
        com.sun.star.text.XTextRangeCompare compare =
                UnoRuntime.queryInterface(com.sun.star.text.XTextRangeCompare.class, text);
        if (compare != null && compare.compareRegionEnds(line, text.getEnd()) > 0) {
            return false;   // a line below it: this is a blank line of the code, not the end
        }
        return isEmptyLine(line);
    }

    /** True for a line of the code that holds nothing: spaces, tabs, non-breaking spaces. */
    private static boolean blankLine(String line) {
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (!Character.isWhitespace(c) && c != '\u00A0' && c != '\u2007'
                    && c != '\u202F' && c != '\u200B' && c != '\uFEFF') {
                return false;
            }
        }
        return true;
    }

    /**
     * The lines of code held in the one cell of a part, in order, without the empty lines a cell
     * keeps around the code: the one it ends with, and the room left before the code begins.
     *
     * A cell always ends in an empty paragraph — that is where the next line typed into it goes —
     * and it is no line of the code. Joined with it, every part of a listing would end with an empty
     * line, and the listing would grow one per page on every run.
     *
     * The empty line at the top of a part is the room the code was written in: a part written by
     * the cut opens with one, since its lines went into the empty paragraph the new cell began
     * with, and a part carried over from an earlier run opens with the one the step itself left.
     * Neither is the author's, and a listing opens with its code under its title, so it goes as
     * well. An empty line of the code inside a listing is the author's and stays; an empty line of
     * the code at the top of a page of a listing is a line the cut takes to the part it opens,
     * which is the one thing that keeps the lines of a listing whole.
     */
    static List<String> linesOf(XTextDocument doc, XTextTable table) throws Exception {
        List<Paragraph> paragraphs =
                com.example.officeformatter.util.ListingTables.paragraphsOf(doc, table);
        List<String> lines = new ArrayList<String>();
        List<Paragraph> kept = new ArrayList<Paragraph>();
        for (Paragraph p : paragraphs) {
            lines.add(p.text());
            kept.add(p);
        }
        // The empty lines at the end of the cell go: the one a cell of Writer keeps for the next
        // line typed into it, and the ones the cutting of a part left behind it. No empty line of
        // the code is lost with them: the cut of a page sends the empty line the break falls on
        // into the part below, never into the part above (see ListingsStep#splitTable).
        while (lines.size() > 1 && blankLine(lines.get(lines.size() - 1))) {
            lines.remove(lines.size() - 1);
            kept.remove(kept.size() - 1);
        }
        // An empty line at the top of a cell that is not set as a line of the code is not a line of
        // the code either: it is where the paragraph of a "Продолжение листинга N" line stood, a
        // line an earlier run put above a part and this one has taken away. An empty line of the
        // code — a blank line the author wrote, one the cut sent into this part — carries the style
        // of the code, as every line the step writes does, and it stays.
        while (lines.size() > 1 && blankLine(lines.get(0)) && isNotCode(kept.get(0))) {
            lines.remove(0);
            kept.remove(0);
        }
        if (lines.isEmpty()) {
            lines.add("");
        }
        return lines;
    }

    /** True if the paragraph is not one of the lines of the code: it was never styled as one. */
    private static boolean isNotCode(Paragraph p) {
        try {
            return !com.example.officeformatter.util.StyleNames.PARA_LISTING.equals(p.appliedStyle());
        } catch (Exception noStyle) {
            return true;
        }
    }

    /** The table a part holds, as a property set, for the calls that write to the table itself. */
    static XPropertySet properties(XTextTable table) {
        return UnoRuntime.queryInterface(XPropertySet.class, table);
    }

    /** The position the table hangs at in the document's text. */
    static XTextRange anchor(XTextTable table) {
        return com.example.officeformatter.util.ListingTables.anchor(table);
    }
}
