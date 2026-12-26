package com.example.officeformatter.util;

import com.sun.star.beans.XPropertySet;
import com.sun.star.container.XEnumeration;
import com.sun.star.container.XEnumerationAccess;
import com.sun.star.container.XIndexAccess;
import com.sun.star.lang.XServiceInfo;
import com.sun.star.table.XCell;
import com.sun.star.table.XColumnRowRange;
import com.sun.star.text.XText;
import com.sun.star.text.XTextContent;
import com.sun.star.text.XTextDocument;
import com.sun.star.text.XTextCursor;
import com.sun.star.text.XTextRange;
import com.sun.star.text.XTextTable;
import com.sun.star.text.XTextTablesSupplier;
import com.sun.star.uno.UnoRuntime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The single-cell tables a listing is written in, and the paragraphs of one cell.
 *
 * A listing is marked by its container: the author wraps the lines of code in a table of one row
 * and one column, and every such table is a listing. A table with more than one cell is an ordinary
 * table of the document — a figure, a schedule, a form — and this class never touches one, nor
 * does any step of the extension.
 *
 * The table is the container, so the lines of code inside it are paragraphs of a text of their own:
 * the enumeration of the document's text hands out the table, not the lines inside it. Everything
 * that walks the document therefore has to step in and out of a cell, which is what the methods
 * here are for.
 */
public final class ListingTables {

    /** One row and one column: the only shape a listing is written in. */
    private static final int CELLS_IN_A_LISTING = 1;

    private ListingTables() {
    }

    /**
     * The single-cell tables of the document, in the order they stand in it.
     *
     * The name access of the document gives the tables in no promised order, and the positions of
     * them are what the step works with; they are sorted by where they stand.
     */
    public static List<XTextTable> listings(XTextDocument doc) throws Exception {
        XTextTablesSupplier supplier = UnoRuntime.queryInterface(XTextTablesSupplier.class, doc);
        if (supplier == null) {
            return new ArrayList<XTextTable>();
        }
        Object names = supplier.getTextTables();
        com.sun.star.container.XNameAccess access =
                UnoRuntime.queryInterface(com.sun.star.container.XNameAccess.class, names);
        if (access == null) {
            return new ArrayList<XTextTable>();
        }
        List<XTextTable> found = new ArrayList<XTextTable>();
        for (String name : access.getElementNames()) {
            XTextTable table = UnoRuntime.queryInterface(XTextTable.class, access.getByName(name));
            if (table != null && isSingleCell(table)) {
                found.add(table);
            }
        }
        return inDocumentOrder(doc, found);
    }

    /**
     * True if the table holds one cell: one row and one column. A table of more than one cell
     * belongs to the document and is never a listing.
     */
    public static boolean isSingleCell(XTextTable table) {
        if (table == null) {
            return false;
        }
        // The rows and the columns are asked of the table itself. A text table of Writer does not
        // carry the table.XColumnRowRange interface — it is XTextTable and XCellRange and a few
        // others, and getRows() of XTextTable is where its shape comes from. Asking the range
        // interface answered null on every real document, and a table that is never recognised
        // is a listing that is never styled, never cut and never continued.
        int rows = rows(table);
        int columns = columns(table);
        return rows > 0 && columns > 0 && rows * columns == CELLS_IN_A_LISTING;
    }

    private static int count(Object rowsOrColumns) {
        if (rowsOrColumns instanceof XIndexAccess) {
            return ((XIndexAccess) rowsOrColumns).getCount();
        }
        return -1;
    }

    /**
     * The tables in the order they stand in the document, which is the order of their anchors: a
     * table hangs at a position of the text, and the text can compare the positions.
     */
    private static List<XTextTable> inDocumentOrder(XTextDocument doc, List<XTextTable> tables)
            throws Exception {
        final com.sun.star.text.XTextRangeCompare compare =
                UnoRuntime.queryInterface(com.sun.star.text.XTextRangeCompare.class, doc.getText());
        final java.util.Map<XTextTable, XTextRange> anchor =
                new java.util.IdentityHashMap<XTextTable, XTextRange>();
        for (XTextTable table : tables) {
            XTextContent content = UnoRuntime.queryInterface(XTextContent.class, table);
            anchor.put(table, content == null ? null : content.getAnchor());
        }
        Collections.sort(tables, new java.util.Comparator<XTextTable>() {
            public int compare(XTextTable a, XTextTable b) {
                XTextRange first = anchor.get(a);
                XTextRange second = anchor.get(b);
                if (first == null || second == null) {
                    return 0;
                }
                try {
                    // compareRegionStarts says 1 when its first range starts BEFORE its second
                    // one, which is the opposite of what a comparator answers: the anchors are
                    // handed over the other way round, so that the tables come out in the order
                    // they stand in the document, whatever sign the producer uses.
                    return compare.compareRegionStarts(second, first);
                } catch (Exception differentTexts) {
                    return 0;
                }
            }
        });
        return tables;
    }

    /** The position a listing hangs at: where the table was put into the text. */
    public static XTextRange anchor(XTextTable table) {
        XTextContent content = UnoRuntime.queryInterface(XTextContent.class, table);
        return content == null ? null : content.getAnchor();
    }

    /** The text of the one cell of a listing: what the lines of code are written in. */
    public static XText textOf(XTextTable table) {
        return textOf(table, "A1");
    }

    public static XText textOf(XTextTable table, String cellName) {
        XCell cell = table.getCellByName(cellName);
        return cell == null ? null : UnoRuntime.queryInterface(XText.class, cell);
    }

    /** The cell itself: a text, and the properties of the cell around it. */
    public static XPropertySet propertiesOf(XTextTable table) {
        XCell cell = table.getCellByName("A1");
        return UnoRuntime.queryInterface(XPropertySet.class, cell);
    }

    /**
     * The paragraphs of one cell, in the order they stand in it. The whole cell, every paragraph
     * of it: a listing is a run of paragraphs in the cell and nothing else is there.
     */
    public static List<Paragraph> paragraphsOf(XTextDocument doc, XTextTable table) throws Exception {
        return paragraphsOf(doc, table, "A1");
    }

    public static List<Paragraph> paragraphsOf(XTextDocument doc, XTextTable table, String cellName)
            throws Exception {
        XText text = textOf(table, cellName);
        if (text == null) {
            return new ArrayList<Paragraph>();
        }
        XEnumerationAccess access = UnoRuntime.queryInterface(XEnumerationAccess.class, text);
        XEnumeration enumeration = access.createEnumeration();
        List<Paragraph> paragraphs = new ArrayList<Paragraph>();
        while (enumeration.hasMoreElements()) {
            Object element = enumeration.nextElement();
            XServiceInfo info = UnoRuntime.queryInterface(XServiceInfo.class, element);
            if (info == null || !info.supportsService("com.sun.star.text.Paragraph")) {
                continue;   // a nested table of the cell: not a line of the code
            }
            paragraphs.add(Paragraph.inCell(element, doc));
        }
        return paragraphs;
    }

    /**
     * Takes the empty lines off the top of the one cell of a listing, and says how many went.
     *
     * A listing opens with a line of code: the title above it names it, and an empty line between
     * the two is not a line of the code but the room the code used to stand in. A cell that opens
     * with one is a cell whose first line came from a paragraph written to before the step read it
     * — a run of highlighted paragraphs lifted into the cell keeps the break the run opened with —
     * and the empty line it carries is not what the author wrote.
     *
     * Only the lines above the first line of code go, and only while the cell holds a line of code
     * below them: a listing of nothing but empty lines is a listing as the author left it.
     */
    public static int trimStart(XTextTable table) throws Exception {
        XText text = textOf(table);
        if (text == null) {
            return 0;
        }
        int removed = 0;
        for (int guard = 0; guard < 512; guard++) {
            List<XTextRange> lines = paragraphRanges(text);
            if (lines.size() < 2 || !blank(lines.get(0).getString())) {
                break;
            }
            boolean code = false;
            for (int i = 1; i < lines.size(); i++) {
                if (!blank(lines.get(i).getString())) {
                    code = true;
                    break;
                }
            }
            if (!code) {
                break;
            }
            XTextCursor cursor = text.createTextCursorByRange(lines.get(1).getStart());
            cursor.goLeft((short) 1, true);     // the break that made the empty line
            cursor.setString("");
            removed++;
        }
        return removed;
    }

    /** The ranges of the paragraphs of a text, in the order they stand in it. */
    private static List<XTextRange> paragraphRanges(XText text) throws Exception {
        List<XTextRange> ranges = new ArrayList<XTextRange>();
        XEnumerationAccess access = UnoRuntime.queryInterface(XEnumerationAccess.class, text);
        if (access == null) {
            return ranges;
        }
        XEnumeration enumeration = access.createEnumeration();
        while (enumeration.hasMoreElements()) {
            Object element = enumeration.nextElement();
            XServiceInfo info = UnoRuntime.queryInterface(XServiceInfo.class, element);
            if (info == null || !info.supportsService("com.sun.star.text.Paragraph")) {
                continue;
            }
            XTextRange range = UnoRuntime.queryInterface(XTextRange.class, element);
            if (range != null) {
                ranges.add(range);
            }
        }
        return ranges;
    }

    /** True for a paragraph that holds nothing: spaces, tabs, non-breaking spaces at the most. */
    private static boolean blank(Paragraph p) {
        return blank(p.text());
    }

    /** True for a text that holds nothing, as an empty line of a cell does. */
    private static boolean blank(String text) {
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
     * The lines of code held in the one cell of a listing: the paragraphs of the cell, less the
     * empty one every cell of Writer ends with.
     *
     * A cell always holds at least one paragraph, and the last of them is the place the next line
     * would be written at; a listing of ten lines has eleven paragraphs in its cell. The count is
     * what tells a listing that can stand on one page from one that cannot, so the empty tail is
     * not a line of the code — but a blank line between two lines of the code is, since it takes a
     * line of the page as any other does.
     */
    public static int rowsOfCell(XTextTable table) throws Exception {
        XText text = textOf(table);
        if (text == null) {
            return 0;
        }
        List<XTextRange> lines = paragraphRanges(text);
        int tail = 0;       // blank paragraphs at the end of the cell: not lines of the code
        int count = 0;
        for (XTextRange range : lines) {
            if (blank(range.getString())) {
                tail++;
                continue;
            }
            count += tail + 1;
            tail = 0;
        }
        return count;
    }

    /** The number of rows of the table, or 0 if it is not one. */
    public static int rows(XTextTable table) {
        if (table == null) {
            return 0;
        }
        try {
            int rows = count(table.getRows());
            if (rows >= 0) {
                return rows;        // what XTextTable says, which is where the shape comes from
            }
            // A table that hands out no rows of its own: whatever else it can say about its shape.
            XColumnRowRange range = UnoRuntime.queryInterface(XColumnRowRange.class, table);
            return range == null ? 0 : Math.max(0, count(range.getRows()));
        } catch (Exception notATable) {
            return 0;
        }
    }

    /** The number of columns of the table, or 0 if it is not one. */
    public static int columns(XTextTable table) {
        if (table == null) {
            return 0;
        }
        try {
            int columns = count(table.getColumns());
            if (columns >= 0) {
                return columns;
            }
            XColumnRowRange range = UnoRuntime.queryInterface(XColumnRowRange.class, table);
            return range == null ? 0 : Math.max(0, count(range.getColumns()));
        } catch (Exception notATable) {
            return 0;
        }
    }

}
