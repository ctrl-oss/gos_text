package com.example.officeformatter.steps;

import com.example.officeformatter.FormattingContext;
import com.example.officeformatter.FormattingStep;
import com.example.officeformatter.util.PageStyleAssignment;
import com.example.officeformatter.util.StyleNames;
import com.example.officeformatter.util.Styles;
import com.example.officeformatter.util.Units;
import com.sun.star.beans.XPropertySet;
import com.sun.star.style.PageStyleLayout;
import com.sun.star.text.XTextDocument;

/**
 * Requirement 1: page parameters.
 *  - A4 (210 x 297 mm), portrait;
 *  - margins: left 30 mm, right 15 mm, top and bottom 20 mm on the main pages;
 *  - no mirrored margins, no difference between odd and even pages.
 *
 * Page size, orientation and parity settings are applied to the main and title-page
 * styles. The title page keeps its existing margins; only the main style receives
 * the document's prescribed margins.
 */
public final class PageSetupStep implements FormattingStep {

    private static final String[] PAGE_STYLES = { StyleNames.PAGE_MAIN, StyleNames.PAGE_FIRST };

    @Override
    public String titleKey() {
        return "step.pageSetup";
    }

    @Override
    public void apply(FormattingContext ctx) throws Exception {
        XTextDocument doc = ctx.document();
        // First Page is a virtual built-in style in many imported documents. Seed its margins from
        // the existing page style before Standard is changed to the required body margins.
        PageStyleAssignment.preserveFirstPageMargins(doc, StyleNames.PAGE_MAIN,
                StyleNames.PAGE_FIRST);

        for (String name : PAGE_STYLES) {
            XPropertySet style = Styles.pageStyle(doc, name);

            // Both styles use the requested paper size/orientation and parity settings.
            style.setPropertyValue("IsLandscape", Boolean.FALSE);
            style.setPropertyValue("Width", Units.mm(210));
            style.setPropertyValue("Height", Units.mm(297));

            // PageStyleLayout.ALL = "Right and left": one layout for both sides, not mirrored.
            style.setPropertyValue("PageStyleLayout", PageStyleLayout.ALL);
            // One header/footer for odd and even pages alike.
            style.setPropertyValue("HeaderIsShared", Boolean.TRUE);
            style.setPropertyValue("FooterIsShared", Boolean.TRUE);
        }

        XPropertySet main = Styles.pageStyle(doc, StyleNames.PAGE_MAIN);
        main.setPropertyValue("LeftMargin", Units.mm(30));
        main.setPropertyValue("RightMargin", Units.mm(15));
        main.setPropertyValue("TopMargin", Units.mm(20));
        main.setPropertyValue("BottomMargin", Units.mm(20));
    }
}
