package com.example.officeformatter.steps;

import com.example.officeformatter.FormattingContext;
import com.example.officeformatter.FormattingStep;
import com.example.officeformatter.util.BodyText;
import com.example.officeformatter.util.Paragraph;
import com.example.officeformatter.util.StyleNames;
import com.example.officeformatter.util.Styles;
import com.example.officeformatter.util.TitlePage;
import com.example.officeformatter.util.Typography;
import com.sun.star.beans.XPropertySet;
import com.sun.star.style.LineSpacing;
import com.sun.star.style.LineSpacingMode;
import com.sun.star.style.ParagraphAdjust;
import com.sun.star.text.XTextDocument;

/**
 * Requirement 3: main text style.
 *  - Times New Roman, 14 pt, black;
 *  - 1.5 line spacing, 1.25 cm first-line indent, justified, with no space before or after;
 *  - manual font, size, colour, indent and paragraph-spacing overrides removed from body paragraphs.
 *
 * The formatting lives in "Body Text" and NOT in "Default Paragraph Style": a first-line
 * indent and justification set on the default style would be inherited by the footer
 * (shifting the page number off-centre), table cells, captions and so on.
 * Ordinary paragraphs found in "Default Paragraph Style" are therefore moved to
 * "Body Text".
 *
 * Which paragraphs are body text? Top-level paragraphs that
 *  - are in "Default Paragraph Style" or "Body Text" (so not headings, lists, captions...);
 *  - are not in a table, frame, header, footer or footnote;
 *  - are not on the title page;
 *  - are not empty (an empty or picture-only paragraph is not text);
 *  - are not in a list and are not table/figure captions ("Таблица 1 – ...");
 *  - are not centred or right-aligned (captions, signatures, figures).
 *
 * When a paragraph is moved to "Body Text", its bold/italic/underline is kept. That is what lets
 * BodyTextStep run before or after StructuralHeadingsStep: a bold unnumbered line that BodyTextStep moves to "Body Text"
 * is still recognised by StructuralHeadingsStep, which accepts both body styles.
 */
public final class BodyTextStep implements FormattingStep {

    @Override
    public String titleKey() {
        return "step.bodyText";
    }

    @Override
    public void apply(FormattingContext ctx) throws Exception {
        XTextDocument doc = ctx.document();

        configureStyle(Styles.paragraphStyle(doc, StyleNames.PARA_BODY));

        TitlePage titlePage = ctx.titlePage();
        for (Paragraph p : Paragraph.topLevel(doc)) {
            if (isBodyParagraph(p, titlePage)) {
                BodyText.apply(p);
            }
        }
    }

    private void configureStyle(XPropertySet style) throws Exception {
        Typography.applyBaseFont(style);

        LineSpacing oneAndHalf = new LineSpacing();
        oneAndHalf.Mode = LineSpacingMode.PROP; // proportional
        oneAndHalf.Height = 150;                // 150 %
        style.setPropertyValue("ParaLineSpacing", oneAndHalf);

        style.setPropertyValue("ParaFirstLineIndent", Typography.FIRST_LINE_INDENT);
        style.setPropertyValue("ParaLeftMargin", 0);
        style.setPropertyValue("ParaRightMargin", 0);
        style.setPropertyValue("ParaTopMargin", 0);
        style.setPropertyValue("ParaBottomMargin", 0);
        style.setPropertyValue("ParaAdjust", ParagraphAdjust.BLOCK);
    }

    private boolean isBodyParagraph(Paragraph p, TitlePage titlePage) throws Exception {
        if (!StyleNames.isBodyStyle(p.styleName())) {
            return false;
        }
        if (p.text().trim().isEmpty() || p.isInList() || p.isCaptionLike()) {
            return false;
        }
        int adjust = p.adjust();
        if (adjust == ParagraphAdjust.CENTER_value || adjust == ParagraphAdjust.RIGHT_value) {
            return false;
        }
        return !titlePage.contains(p.range());
    }
}
