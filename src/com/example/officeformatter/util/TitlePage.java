package com.example.officeformatter.util;

import com.sun.star.frame.XController;
import com.sun.star.frame.XModel;
import com.sun.star.text.XPageCursor;
import com.sun.star.text.XText;
import com.sun.star.text.XTextDocument;
import com.sun.star.text.XTextRange;
import com.sun.star.text.XTextRangeCompare;
import com.sun.star.text.XTextViewCursor;
import com.sun.star.text.XTextViewCursorSupplier;
import com.sun.star.uno.UnoRuntime;

/**
 * Knows where the title page ends, so that steps which restyle paragraphs
 * (body text, structural headings) can leave the title page alone: its
 * centred, differently sized lines are not body text.
 *
 * "Title page" means "everything on the first page of the document", which is
 * how PageNumberingStep treats it as well. The page boundary comes from the layout, found
 * with the view cursor, because it cannot be derived from the text alone
 * (a page break may come from a manual break or from a paragraph style).
 */
public final class TitlePage {

    private final XTextRangeCompare compare;
    /** First position of page 2, or null if the document has a single page. */
    private final XTextRange pageTwoStart;
    /** What compareRegionStarts returns when its first argument is the earlier one. */
    private final int beforeSign;
    /** Used when page 2 starts in a table cell and cannot be compared with body-text ranges. */
    private final XTextViewCursor view;
    private final XPageCursor pages;
    private final int pageTwoNumber;

    private TitlePage(XTextRangeCompare compare, XTextRange pageTwoStart, int beforeSign,
            XTextViewCursor view, XPageCursor pages, int pageTwoNumber) {
        this.compare = compare;
        this.pageTwoStart = pageTwoStart;
        this.beforeSign = beforeSign;
        this.view = view;
        this.pages = pages;
        this.pageTwoNumber = pageTwoNumber;
    }

    public static TitlePage locate(XTextDocument doc) throws Exception {
        XText text = doc.getText();
        XTextRangeCompare compare = UnoRuntime.queryInterface(XTextRangeCompare.class, text);

        XModel model = UnoRuntime.queryInterface(XModel.class, doc);
        XController controller = model == null ? null : model.getCurrentController();
        XTextViewCursorSupplier supplier = controller == null ? null
                : UnoRuntime.queryInterface(XTextViewCursorSupplier.class, controller);
        if (supplier == null) {
            return new TitlePage(compare, null, 0, null, null, 0); // no view, no layout: cannot tell
        }

        XTextViewCursor view = supplier.getViewCursor();
        XPageCursor pages = UnoRuntime.queryInterface(XPageCursor.class, view);
        if (pages == null) {
            return new TitlePage(compare, null, 0, view, null, 0);
        }
        XTextRange saved = view.getStart();
        XTextRange pageTwoStart = null;
        int pageTwoNumber = 0;
        try {
            view.gotoRange(text.getStart(), false);
            if (pages.jumpToNextPage()) {
                pages.jumpToStartOfPage();
                pageTwoStart = view.getStart();
                pageTwoNumber = pages.getPage();
            }
        } finally {
            view.gotoRange(saved, false); // put the user's cursor back
        }

        // compareRegionStarts returns +1 or -1 for "first is earlier"; rather than
        // trusting memory of which, calibrate with a pair whose order we know:
        // the start of the document is certainly before the start of page 2. Some layouts put the
        // page boundary in a table cell, where the body-text comparator must refuse to compare it;
        // contains() then uses the page cursor below.
        int sign = 0;
        if (pageTwoStart != null && compare != null) {
            try {
                sign = compare.compareRegionStarts(text.getStart(), pageTwoStart);
            } catch (com.sun.star.lang.IllegalArgumentException otherText) {
                sign = 0;
            }
        }
        return new TitlePage(compare, pageTwoStart, sign, view, pages, pageTwoNumber);
    }

    /** True if the paragraph (or other range) starts before the second page does. */
    public boolean contains(XTextRange range) throws Exception {
        if (pageTwoStart == null) {
            return false;
        }
        if (compare != null && beforeSign != 0) {
            try {
                return compare.compareRegionStarts(range.getStart(), pageTwoStart) == beforeSign;
            } catch (com.sun.star.lang.IllegalArgumentException otherText) {
                // A page boundary inside a cell cannot be compared with a range in the document's
                // body text. Ask Writer's layout for the page of this range instead.
            }
        }
        if (view == null || pages == null || pageTwoNumber == 0) {
            return false;
        }
        XTextRange saved = view.getStart();
        try {
            view.gotoRange(range.getStart(), false);
            return pages.getPage() < pageTwoNumber;
        } finally {
            view.gotoRange(saved, false);
        }
    }
}
