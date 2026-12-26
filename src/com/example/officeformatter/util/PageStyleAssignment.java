package com.example.officeformatter.util;

import com.sun.star.beans.PropertyState;
import com.sun.star.beans.XPropertySet;
import com.sun.star.beans.XPropertyState;
import com.sun.star.container.XEnumeration;
import com.sun.star.container.XEnumerationAccess;
import com.sun.star.lang.XServiceInfo;
import com.sun.star.text.XText;
import com.sun.star.text.XTextCursor;
import com.sun.star.text.XTextDocument;
import com.sun.star.text.XTextRange;
import com.sun.star.text.XTextTable;
import com.sun.star.uno.UnoRuntime;

/** Assigns the first-page style to the first actual content, including a leading table. */
public final class PageStyleAssignment {

    private static final String[] PAGE_MARGINS = {
        "LeftMargin", "RightMargin", "TopMargin", "BottomMargin"
    };

    private PageStyleAssignment() {
    }

    /**
     * A built-in "First Page" style can be virtual and carry Writer's default margins, even when
     * the document's first page uses a different style with intentional margins. Preserve the
     * source style's margins before the main style is changed. Once the first-page style is
     * physical, its margins are user/document state and are left alone on later runs.
     */
    public static void preserveFirstPageMargins(XTextDocument doc, String sourcePageStyleName,
            String firstPageStyleName) throws Exception {
        XPropertySet first = Styles.pageStyle(doc, firstPageStyleName);
        Object physical;
        try {
            physical = first.getPropertyValue("IsPhysical");
        } catch (Exception unsupported) {
            return; // without the physical-style flag, do not overwrite an existing style
        }
        if (!Boolean.FALSE.equals(physical)) {
            return;
        }

        XPropertySet source = Styles.pageStyle(doc, sourcePageStyleName);
        for (String property : PAGE_MARGINS) {
            first.setPropertyValue(property, source.getPropertyValue(property));
        }
    }

    /**
     * Applies a page style to the first actual content. A document may begin with a table; a cursor
     * at {@code doc.getText().getStart()} can resolve to the paragraph after it, leaving the cover
     * on the main style. Writer's table-level {@code PageDescName} property is the right way to
     * style a leading table: it starts the table on the named page style. The paragraph-level
     * assignment used by an earlier version is cleared when found so it cannot compete with that
     * table-level assignment.
     */
    public static void assignFirstPage(XTextDocument doc, String pageStyleName) throws Exception {
        XText body = doc.getText();
        XEnumerationAccess access = UnoRuntime.queryInterface(XEnumerationAccess.class, body);
        if (access != null) {
            XEnumeration elements = access.createEnumeration();
            while (elements.hasMoreElements()) {
                Object element = elements.nextElement();
                XTextTable table = UnoRuntime.queryInterface(XTextTable.class, element);
                if (table != null) {
                    XPropertySet tableProps = UnoRuntime.queryInterface(XPropertySet.class, table);
                    if (tableProps != null) {
                        clearLegacyCellAssignment(table, pageStyleName);
                        tableProps.setPropertyValue("PageDescName", pageStyleName);
                        return;
                    }
                    XText firstCell = ListingTables.textOf(table, "A1");
                    if (assignFirstParagraph(firstCell, pageStyleName)) {
                        return;
                    }
                    break;
                }

                XServiceInfo info = UnoRuntime.queryInterface(XServiceInfo.class, element);
                if (info != null && info.supportsService("com.sun.star.text.Paragraph")) {
                    XPropertySet paragraph = UnoRuntime.queryInterface(XPropertySet.class, element);
                    if (paragraph != null) {
                        paragraph.setPropertyValue("PageDescName", pageStyleName);
                        return;
                    }
                    XTextRange range = UnoRuntime.queryInterface(XTextRange.class, element);
                    if (assignAtRange(range, pageStyleName)) {
                        return;
                    }
                }
            }
        }

        // Empty documents and producers with no usable enumeration retain the document-start
        // behavior as a last resort.
        assignAtRange(body.getStart(), pageStyleName);
    }

    /** Removes this helper's earlier paragraph-level assignment from the first cell, if present. */
    private static void clearLegacyCellAssignment(XTextTable table, String pageStyleName)
            throws Exception {
        XText firstCell = ListingTables.textOf(table, "A1");
        if (firstCell == null) {
            return;
        }
        XEnumerationAccess access = UnoRuntime.queryInterface(XEnumerationAccess.class, firstCell);
        if (access == null) {
            return;
        }
        XEnumeration paragraphs = access.createEnumeration();
        while (paragraphs.hasMoreElements()) {
            Object element = paragraphs.nextElement();
            XServiceInfo info = UnoRuntime.queryInterface(XServiceInfo.class, element);
            if (info == null || !info.supportsService("com.sun.star.text.Paragraph")) {
                continue;
            }
            XTextRange range = UnoRuntime.queryInterface(XTextRange.class, element);
            if (range == null) {
                return;
            }
            XTextCursor cursor = firstCell.createTextCursorByRange(range.getStart());
            XPropertySet properties = UnoRuntime.queryInterface(XPropertySet.class, cursor);
            XPropertyState state = UnoRuntime.queryInterface(XPropertyState.class, cursor);
            if (properties != null && state != null
                    && pageStyleName.equals(properties.getPropertyValue("PageDescName"))
                    && state.getPropertyState("PageDescName") == PropertyState.DIRECT_VALUE) {
                state.setPropertyToDefault("PageDescName");
            }
            return; // only the first paragraph is relevant to a leading table
        }
    }

    private static boolean assignFirstParagraph(XText text, String pageStyleName) throws Exception {
        if (text == null) {
            return false;
        }
        XEnumerationAccess access = UnoRuntime.queryInterface(XEnumerationAccess.class, text);
        if (access != null) {
            XEnumeration paragraphs = access.createEnumeration();
            while (paragraphs.hasMoreElements()) {
                Object element = paragraphs.nextElement();
                XServiceInfo info = UnoRuntime.queryInterface(XServiceInfo.class, element);
                if (info == null || !info.supportsService("com.sun.star.text.Paragraph")) {
                    continue;
                }
                XPropertySet paragraph = UnoRuntime.queryInterface(XPropertySet.class, element);
                if (paragraph != null) {
                    paragraph.setPropertyValue("PageDescName", pageStyleName);
                    return true;
                }
                return assignAtRange(UnoRuntime.queryInterface(XTextRange.class, element),
                        pageStyleName);
            }
        }
        return assignAtRange(text.getStart(), pageStyleName);
    }

    private static boolean assignAtRange(XTextRange range, String pageStyleName) throws Exception {
        if (range == null) {
            return false;
        }
        XText text = range.getText();
        if (text == null) {
            return false;
        }
        XTextCursor cursor = text.createTextCursorByRange(range.getStart());
        XPropertySet paragraph = UnoRuntime.queryInterface(XPropertySet.class, cursor);
        if (paragraph == null) {
            return false;
        }
        paragraph.setPropertyValue("PageDescName", pageStyleName);
        return true;
    }
}
