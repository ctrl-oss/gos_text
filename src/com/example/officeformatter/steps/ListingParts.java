package com.example.officeformatter.steps;

import com.example.officeformatter.util.ListingTables;
import com.example.officeformatter.util.Paragraph;
import com.sun.star.beans.XPropertySet;
import com.sun.star.container.XEnumeration;
import com.sun.star.container.XEnumerationAccess;
import com.sun.star.lang.XServiceInfo;
import com.sun.star.text.XText;
import com.sun.star.text.XTextContent;
import com.sun.star.text.XTextDocument;
import com.sun.star.text.XTextRange;
import com.sun.star.text.XTextTable;
import com.sun.star.uno.UnoRuntime;

import java.util.ArrayList;
import java.util.List;

/**
 * The listings of a document, and joining the parts of each.
 *
 * A listing is written in a table of one row and one column. A listing that runs over a page break
 * is held in more than one such table — one per page — and every one of them is a listing table by
 * the same rule. The parts of one listing are the tables that follow each other, with a
 * "Продолжение листинга N" line (and any blank paragraphs Writer leaves around it) between them.
 * That is the whole of the rule, and it is what lets the parts be merged back into one before the
 * document is laid out again: the author may have written anything into any of the cells, and after
 * the merge it is in one cell, in order, as it was.
 *
 * A table with more than one cell belongs to the document — a figure, a schedule, a form — and no
 * step of this extension touches one.
 */
final class ListingParts {

    /** The elements of the document's text, top to bottom, with each table kept as itself. */
    static final class Elements {
        /** A paragraph, or null where a table stands. */
        final List<Paragraph> paragraphs = new ArrayList<Paragraph>();
        /** The table that stands at each index where {@link #paragraphs} holds null. */
        final java.util.Map<Integer, XTextTable> tables = new java.util.HashMap<Integer, XTextTable>();

        XTextTable tableAt(int index) {
            return tables.get(Integer.valueOf(index));
        }
    }

    private ListingParts() {
    }

    /**
     * Reads the text of the document: every paragraph as a paragraph, every table as itself, in
     * the order they stand in. A table of more than one cell is recorded as a table but is never
     * taken for a listing.
     */
    static Elements elements(XTextDocument doc) throws Exception {
        Elements found = new Elements();
        XEnumerationAccess access = UnoRuntime.queryInterface(XEnumerationAccess.class, doc.getText());
        XEnumeration enumeration = access.createEnumeration();
        int index = 0;
        while (enumeration.hasMoreElements()) {
            Object element = enumeration.nextElement();
            XServiceInfo info = UnoRuntime.queryInterface(XServiceInfo.class, element);
            if (info != null && info.supportsService("com.sun.star.text.Paragraph")) {
                found.paragraphs.add(Paragraph.inCell(element, doc));
            } else {
                found.paragraphs.add(null);
                XTextTable table = UnoRuntime.queryInterface(XTextTable.class, element);
                if (table != null && ListingTables.isSingleCell(table)) {
                    found.tables.put(Integer.valueOf(index), table);
                }
            }
            index++;
        }
        return found;
    }

    /**
     * The listings of the document, in the order they stand in it, the parts of each together.
     *
     * @param continuation true for a paragraph that is a "Продолжение листинга N" line; blank
     *                     paragraphs are also allowed around that marker
     * @param titleOf      the title above the listing whose table stands at an index, or null
     */
    static List<Listing> collect(Elements elements, Continuation continuation, TitleLookup titleOf)
            throws Exception {
        List<Listing> listings = new ArrayList<Listing>();
        Listing current = null;
        List<Paragraph> sequence = elements.paragraphs;
        for (int i = 0; i < sequence.size(); i++) {
            if (sequence.get(i) != null) {
                continue;
            }
            XTextTable table = elements.tableAt(i);
            if (table == null) {
                current = null;     // a table of more than one cell: the listing ends here
                continue;
            }
            if (current != null && separatedByContinuationAndBlanks(sequence, current.lastIndex, i,
                    continuation)) {
                current.parts.add(table);
                current.lastIndex = i;
                continue;
            }
            current = new Listing();
            current.parts.add(table);
            current.firstIndex = i;
            current.lastIndex = i;
            current.title = titleOf.titleAt(i);
            listings.add(current);
        }
        return listings;
    }

    /** A paragraph that is a continuation line, by whatever rule the step uses. */
    interface Continuation {
        boolean is(Paragraph p);
    }

    /** The title above the table that stands at the given index of the sequence. */
    interface TitleLookup {
        Paragraph titleAt(int index) throws Exception;
    }

    /**
     * True if the tables are adjacent, or a continuation line and only blank paragraphs stand
     * between them. A blank paragraph by itself does not join two listings: a continuation marker
     * must be present whenever there is anything between the tables.
     */
    private static boolean separatedByContinuationAndBlanks(List<Paragraph> sequence, int after,
            int index, Continuation continuation) {
        if (index == after + 1) {
            return true;
        }
        boolean sawContinuation = false;
        for (int i = after + 1; i < index; i++) {
            Paragraph p = sequence.get(i);
            if (p == null) {
                return false;       // an unrelated table stands between the parts
            }
            if (continuation.is(p)) {
                sawContinuation = true;
            } else if (!isBlank(p)) {
                return false;       // ordinary text, including a listing title, starts another part
            }
        }
        return sawContinuation;
    }

    /** Blank separators left by Writer are harmless only alongside a continuation marker. */
    private static boolean isBlank(Paragraph paragraph) {
        String text = paragraph.text();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!Character.isWhitespace(c) && c != '\u00A0' && c != '\u2007' && c != '\u202F'
                    && c != '\u200B' && c != '\uFEFF') {
                return false;
            }
        }
        return true;
    }

    /**
     * Joins the parts of a listing: the text of every part after the first is moved to the end of
     * the first, and the emptied tables are taken out of the document. A listing that is one table
     * is left as it is.
     *
     * @return true if anything was joined
     */
    static boolean join(XTextDocument doc, Listing listing) throws Exception {
        if (!listing.isSplit()) {
            return false;
        }
        XTextTable first = listing.firstPart();
        XText target = Listing.textOf(first);
        // Read every later cell before changing the document. Writer's ranges are live: removing
        // a table while a join is still reading the following parts can move their anchors and
        // make a later read refer to the wrong cell. Append the saved lines once, then remove the
        // old parts from the end of the document back toward the first.
        List<XTextTable> parts = new ArrayList<XTextTable>(listing.parts);
        List<String> appended = new ArrayList<String>();
        for (int i = 1; i < parts.size(); i++) {
            appended.addAll(Listing.linesOf(doc, parts.get(i)));
        }
        Listing.append(target, appended);
        for (int i = parts.size() - 1; i >= 1; i--) {
            XTextContent content = UnoRuntime.queryInterface(XTextContent.class, parts.get(i));
            if (content != null) {
                doc.getText().removeTextContent(content);
            }
        }
        listing.parts.clear();
        listing.parts.add(first);
        return true;
    }

    /**
     * The index in the sequence of the table a part is, by the position it hangs at: the anchor of
     * a table is a range of the document's text, and the paragraph it stands at is the element
     * that stands for the table.
     */
    static int indexOfAnchor(XTextDocument doc, XTextTable table, List<Paragraph> sequence)
            throws Exception {
        XTextRange anchor = ListingTables.anchor(table);
        if (anchor == null) {
            return -1;
        }
        com.sun.star.text.XTextRangeCompare compare =
                UnoRuntime.queryInterface(com.sun.star.text.XTextRangeCompare.class, doc.getText());
        if (compare == null) {
            return -1;
        }
        for (int i = 0; i < sequence.size(); i++) {
            Paragraph p = sequence.get(i);
            if (p == null) {
                continue;
            }
            try {
                if (compare.compareRegionStarts(anchor, p.range().getStart()) == 0) {
                    return i;
                }
            } catch (Exception differentText) {
                // an anchor inside a cell: it is not a position of the document's own text
            }
        }
        return -1;
    }

    /** The property set of a table, for the calls that write to the table itself. */
    static XPropertySet properties(XTextTable table) {
        return UnoRuntime.queryInterface(XPropertySet.class, table);
    }
}
