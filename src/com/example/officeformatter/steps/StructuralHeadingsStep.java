package com.example.officeformatter.steps;

import com.example.officeformatter.FormattingContext;
import com.example.officeformatter.FormattingStep;
import com.example.officeformatter.util.DirectFormatting;
import com.example.officeformatter.util.Paragraph;
import com.example.officeformatter.util.StructuralHeadings;
import com.example.officeformatter.util.StructuralStyle;
import com.example.officeformatter.util.StyleNames;
import com.example.officeformatter.util.Styles;
import com.example.officeformatter.util.TitlePage;
import com.sun.star.text.XTextDocument;

/**
 * Requirement 5: headings of structural elements (INTRODUCTION, CONCLUSION, REFERENCES,
 * APPENDIX ...), which are not numbered.
 *
 * Recognition is in StructuralHeadings: a short, entirely bold, unnumbered paragraph in a body
 * style that is not a caption and not on the title page. Whitespace-only paragraphs are skipped,
 * even if bold; a blank paragraph misclassified by an earlier run is returned to body style.
 *
 * Treatment: the "Структурный заголовок" paragraph style (capital letters, centred, bold, no
 * number, new page), no underline, no full stop at the end. (The title under "ПРИЛОЖЕНИЕ А" is
 * not capitalised and stays on the page of its designation: that is handled by AppendicesStep.)
 */
public final class StructuralHeadingsStep implements FormattingStep {

    @Override
    public String titleKey() {
        return "step.structuralHeadings";
    }

    @Override
    public void apply(FormattingContext ctx) throws Exception {
        XTextDocument doc = ctx.document();
        StructuralStyle.apply(Styles.getOrCreateParagraphStyle(doc, StyleNames.PARA_STRUCTURAL, StyleNames.PARA_DEFAULT), true);

        TitlePage titlePage = ctx.titlePage();
        for (Paragraph p : Paragraph.topLevel(doc)) {
            if (titlePage.contains(p.range())) {
                continue;
            }
            if (StructuralHeadings.isBlankText(p.text())) {
                if (p.hasStyle(StyleNames.PARA_STRUCTURAL)
                        || p.hasStyle(StyleNames.PARA_CONTENTS_HEADING)) {
                    p.setStyle(StyleNames.PARA_BODY);
                    p.resetDirectFormatting("BreakType", "PageDescName", "PageNumberOffset",
                            "ParaKeepTogether");
                }
                continue;
            }
            if (StructuralHeadings.looksLikeOne(p, titlePage)) {
                p.setStyle(StyleNames.PARA_STRUCTURAL);
                p.resetDirectFormatting(DirectFormatting.HEADING);
                p.stripTrailingPeriod();
            }
        }
    }
}
