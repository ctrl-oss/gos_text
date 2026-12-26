package com.example.officeformatter.steps;

import com.example.officeformatter.FormattingContext;
import com.example.officeformatter.FormattingStep;
import com.example.officeformatter.util.Appendices;
import com.example.officeformatter.util.DirectFormatting;
import com.example.officeformatter.util.Paragraph;
import com.example.officeformatter.util.RussianAlphabet;
import com.example.officeformatter.util.StyleNames;
import com.example.officeformatter.util.Styles;
import com.example.officeformatter.util.TitlePage;
import com.example.officeformatter.util.Typography;
import com.sun.star.beans.XPropertySet;
import com.sun.star.style.BreakType;
import com.sun.star.style.ParagraphAdjust;
import com.sun.star.text.XTextDocument;

import java.util.List;
import java.util.regex.Matcher;

/**
 * Requirement 8: appendices.
 *  - paragraphs that begin with the word ПРИЛОЖЕНИЕ get a designation in capital Russian letters,
 *    in document order, starting with А and skipping Ё, З, Й, О, Ч, Ъ, Ы, Ь: ПРИЛОЖЕНИЕ А,
 *    ПРИЛОЖЕНИЕ Б, ПРИЛОЖЕНИЕ В, ПРИЛОЖЕНИЕ Г, ПРИЛОЖЕНИЕ Д, ПРИЛОЖЕНИЕ Е, ПРИЛОЖЕНИЕ Ж, ПРИЛОЖЕНИЕ И ...
 *    An existing designation ("ПРИЛОЖЕНИЕ 3", "Приложение Х") is replaced; anything after it,
 *    such as "(обязательное)", is kept. After the 25th appendix Arabic numerals are used.
 *  - the paragraph after the designation (the title of the appendix) is made bold, centred,
 *    and loses its final full stop.
 *
 * The designation paragraph is recognised if it is short, in a body style or already a structural
 * heading, and either written in capitals ("ПРИЛОЖЕНИЕ ...") or formatted like a structural
 * heading (bold). Its own look (capitals, centred, new page) is handled by StructuralHeadingsStep.
 *
 * The title gets its own style, "Заголовок приложения": bold and centred, but not in capitals,
 * because GOST asks for the title with a capital first letter only. If the paragraph after the
 * designation is empty it is skipped; if a table follows, there is no title.
 *
 * References in the running text ("см. приложение А") are not updated.
 */
public final class AppendicesStep implements FormattingStep {

    /** A longer paragraph after the designation is text, not a title. */
    private static final int MAX_TITLE_LENGTH = 150;

    @Override
    public String titleKey() {
        return "step.appendices";
    }

    @Override
    public void apply(FormattingContext ctx) throws Exception {
        XTextDocument doc = ctx.document();
        TitlePage titlePage = ctx.titlePage();
        configureTitleStyle(Styles.getOrCreateParagraphStyle(doc, StyleNames.PARA_APPENDIX_TITLE, StyleNames.PARA_DEFAULT));

        List<Paragraph> sequence = Paragraph.topLevelSequence(doc);
        int appendix = 0;
        for (int i = 0; i < sequence.size(); i++) {
            Paragraph designation = sequence.get(i);
            if (designation == null || !Appendices.isDesignation(designation, titlePage)) {
                continue;
            }
            rewriteDesignation(designation, RussianAlphabet.appendixDesignation(appendix++));

            Paragraph title = titleAfter(sequence, i, titlePage);
            if (title != null) {
                title.setStyle(StyleNames.PARA_APPENDIX_TITLE);
                title.resetDirectFormatting(DirectFormatting.HEADING);
                title.stripTrailingPeriod();
            }
        }
    }

    /** Replaces the word and any old designation with "ПРИЛОЖЕНИЕ " + the new one. */
    private void rewriteDesignation(Paragraph p, String designation) {
        String text = p.text();
        Matcher m = Appendices.designation(text);
        if (m == null) {
            return;
        }
        String rest = text.substring(m.end());
        String separator = rest.isEmpty() || Character.isWhitespace(rest.charAt(0)) ? "" : " ";
        String prefix = "ПРИЛОЖЕНИЕ " + designation + separator;
        if (!text.startsWith(prefix)) {
            p.replaceLeading(m.end(), prefix);
        }
    }

    private Paragraph titleAfter(List<Paragraph> sequence, int designationIndex, TitlePage titlePage) throws Exception {
        for (int j = designationIndex + 1; j < sequence.size(); j++) {
            Paragraph p = sequence.get(j);
            if (p == null) {
                return null; // a table follows
            }
            String text = p.text().trim();
            if (text.isEmpty()) {
                continue;
            }
            String style = p.styleName();
            boolean plain = StyleNames.isBodyStyle(style) || StyleNames.PARA_STRUCTURAL.equals(style)
                    || StyleNames.PARA_APPENDIX_TITLE.equals(style);
            if (!plain || p.isInList() || text.length() > MAX_TITLE_LENGTH
                    || Appendices.isDesignation(p, titlePage)) {
                return null;
            }
            return p;
        }
        return null;
    }

    private void configureTitleStyle(XPropertySet style) throws Exception {
        Typography.applyBaseFont(style);
        Typography.applyBold(style);

        style.setPropertyValue("ParaAdjust", ParagraphAdjust.CENTER);
        style.setPropertyValue("ParaFirstLineIndent", 0);
        style.setPropertyValue("ParaLeftMargin", 0);
        style.setPropertyValue("ParaRightMargin", 0);
        style.setPropertyValue("ParaIsHyphenation", Boolean.FALSE);
        style.setPropertyValue("ParaKeepTogether", Boolean.TRUE);   // keep with next paragraph
        style.setPropertyValue("BreakType", BreakType.NONE);        // the designation above starts the page
        style.setPropertyValue("FollowStyle", StyleNames.PARA_BODY);
    }
}
