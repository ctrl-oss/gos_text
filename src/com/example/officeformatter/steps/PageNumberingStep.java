package com.example.officeformatter.steps;

import com.example.officeformatter.FormattingContext;
import com.example.officeformatter.FormattingStep;
import com.example.officeformatter.util.PageStyleAssignment;
import com.example.officeformatter.util.StyleNames;
import com.example.officeformatter.util.Styles;
import com.sun.star.beans.XPropertySet;
import com.sun.star.lang.XMultiServiceFactory;
import com.sun.star.style.NumberingType;
import com.sun.star.style.ParagraphAdjust;
import com.sun.star.text.PageNumberType;
import com.sun.star.text.XText;
import com.sun.star.text.XTextContent;
import com.sun.star.text.XTextCursor;
import com.sun.star.text.XTextDocument;
import com.sun.star.uno.UnoRuntime;

/**
 * Requirement 2: page numbering.
 *  - the header is off; the only page-number field is in the footer, with Arabic digits,
 *    centred and no full stop;
 *  - continuous numbering through the whole document, appendices included;
 *  - the title page counts as page 1 but shows no number.
 *
 * Continuous numbering needs no action: Writer numbers continuously unless a
 * paragraph asks for a restart (PageNumberOffset), which this extension never sets.
 * The hidden number on the title page comes from giving it a page style whose
 * footer is switched off.
 */
public final class PageNumberingStep implements FormattingStep {

    @Override
    public String titleKey() {
        return "step.pageNumbering";
    }

    @Override
    public void apply(FormattingContext ctx) throws Exception {
        XTextDocument doc = ctx.document();

        XPropertySet main = Styles.pageStyle(doc, StyleNames.PAGE_MAIN);
        // Imported documents may already have a page-number field in the header. Hide the header
        // so the only visible number is the one this step writes to the footer.
        main.setPropertyValue("HeaderIsOn", Boolean.FALSE);
        main.setPropertyValue("FooterIsOn", Boolean.TRUE);
        fillFooterWithPageNumber(doc, main);

        XPropertySet first = Styles.pageStyle(doc, StyleNames.PAGE_FIRST);
        first.setPropertyValue("HeaderIsOn", Boolean.FALSE);
        first.setPropertyValue("FooterIsOn", Boolean.FALSE);
        // After the title page, Writer switches to the main style by itself.
        first.setPropertyValue("FollowStyle", StyleNames.PAGE_MAIN);

        // Apply the first-page style to the first actual content. A leading table gets the style
        // through its table-level page descriptor, not a paragraph cursor inside its first cell.
        PageStyleAssignment.assignFirstPage(doc, StyleNames.PAGE_FIRST);
    }

    private void fillFooterWithPageNumber(XTextDocument doc, XPropertySet pageStyle) throws Exception {
        XText footer = UnoRuntime.queryInterface(XText.class, pageStyle.getPropertyValue("FooterText"));
        footer.setString(""); // start clean so that running the step twice does not add a second field

        XTextCursor cursor = footer.createTextCursor();
        XPropertySet cursorProps = UnoRuntime.queryInterface(XPropertySet.class, cursor);
        cursorProps.setPropertyValue("ParaAdjust", ParagraphAdjust.CENTER);

        XMultiServiceFactory factory = UnoRuntime.queryInterface(XMultiServiceFactory.class, doc);
        Object field = factory.createInstance("com.sun.star.text.TextField.PageNumber");
        XPropertySet fieldProps = UnoRuntime.queryInterface(XPropertySet.class, field);
        fieldProps.setPropertyValue("NumberingType", NumberingType.ARABIC);
        fieldProps.setPropertyValue("SubType", PageNumberType.CURRENT);
        // Nothing but the field goes into the footer: no full stop, no "page" label.

        footer.insertTextContent(cursor, UnoRuntime.queryInterface(XTextContent.class, field), false);
    }
}
