package com.example.officeformatter.util;

import com.sun.star.beans.XPropertySet;
import com.sun.star.container.XNameAccess;
import com.sun.star.text.TextContentAnchorType;
import com.sun.star.text.XParagraphCursor;
import com.sun.star.text.XText;
import com.sun.star.text.XTextContent;
import com.sun.star.text.XTextCursor;
import com.sun.star.text.XTextDocument;
import com.sun.star.text.XTextGraphicObjectsSupplier;
import com.sun.star.text.XTextRange;
import com.sun.star.text.XTextRangeCompare;
import com.sun.star.uno.UnoRuntime;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

/** Finds the pictures of the document and the top-level paragraph each one is anchored in. */
public final class Figures {

    private Figures() {
    }

    /**
     * Maps the index (in {@code sequence}) of each paragraph that holds pictures to the properties
     * of those pictures. Not included: pictures anchored to a page or to a frame, and pictures
     * in tables, frames, headers, footers and footnotes.
     */
    public static SortedMap<Integer, List<XPropertySet>> byParagraph(XTextDocument doc, List<Paragraph> sequence)
            throws Exception {
        SortedMap<Integer, List<XPropertySet>> result = new TreeMap<Integer, List<XPropertySet>>();
        XTextGraphicObjectsSupplier supplier = UnoRuntime.queryInterface(XTextGraphicObjectsSupplier.class, doc);
        XNameAccess graphics = supplier.getGraphicObjects();
        String[] names = graphics.getElementNames();
        if (names.length == 0) {
            return result;
        }

        XText body = doc.getText();
        XTextRangeCompare compare = UnoRuntime.queryInterface(XTextRangeCompare.class, body);
        List<Integer> real = new ArrayList<Integer>(); // indices of the entries that are paragraphs
        for (int i = 0; i < sequence.size(); i++) {
            if (sequence.get(i) != null) {
                real.add(i);
            }
        }
        if (real.isEmpty()) {
            return result;
        }
        // compareRegionStarts says "+1 or -1" for "first is earlier": calibrate instead of trusting memory.
        int before = 0;
        if (real.size() > 1) {
            before = compare.compareRegionStarts(sequence.get(real.get(0)).range().getStart(),
                    sequence.get(real.get(real.size() - 1)).range().getStart());
        }

        for (String name : names) {
            Object graphic = graphics.getByName(name);
            XPropertySet props = UnoRuntime.queryInterface(XPropertySet.class, graphic);
            XTextContent content = UnoRuntime.queryInterface(XTextContent.class, graphic);

            Object anchorType = props.getPropertyValue("AnchorType");
            if (anchorType instanceof com.sun.star.uno.Enum) {
                int type = ((com.sun.star.uno.Enum) anchorType).getValue();
                if (type == TextContentAnchorType.AT_PAGE_value || type == TextContentAnchorType.AT_FRAME_value) {
                    continue;
                }
            }
            XTextRange anchor = content.getAnchor();
            if (anchor == null || !UnoRuntime.areSame(anchor.getText(), body)) {
                continue; // in a table, a frame, a header, a footnote ...
            }

            XTextCursor cursor = body.createTextCursorByRange(anchor);
            UnoRuntime.queryInterface(XParagraphCursor.class, cursor).gotoStartOfParagraph(false);
            int index = paragraphStartingAt(sequence, real, compare, before, cursor.getStart());
            if (index >= 0) {
                List<XPropertySet> list = result.get(index);
                if (list == null) {
                    list = new ArrayList<XPropertySet>();
                    result.put(index, list);
                }
                list.add(props);
            }
        }
        return result;
    }

    /** Binary search over the paragraphs, which are in document order. */
    private static int paragraphStartingAt(List<Paragraph> sequence, List<Integer> real,
            XTextRangeCompare compare, int before, XTextRange position) throws Exception {
        int low = 0;
        int high = real.size() - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            int index = real.get(mid);
            int c = compare.compareRegionStarts(sequence.get(index).range().getStart(), position);
            if (c == 0) {
                return index;
            }
            if (before != 0 && c == before) {
                low = mid + 1;   // that paragraph starts before the position: look later
            } else {
                high = mid - 1;
            }
        }
        return -1;
    }
}
