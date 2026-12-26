package com.example.officeformatter.steps;

import com.example.officeformatter.FormattingContext;
import com.example.officeformatter.FormattingStep;
import com.example.officeformatter.util.NumberingLevels;
import com.example.officeformatter.util.Paragraph;
import com.example.officeformatter.util.StyleNames;
import com.example.officeformatter.util.Styles;
import com.example.officeformatter.util.Typography;
import com.example.officeformatter.util.TitlePage;
import com.sun.star.beans.XPropertySet;
import com.sun.star.container.XIndexReplace;
import com.sun.star.style.BreakType;
import com.sun.star.text.XChapterNumberingSupplier;
import com.sun.star.text.XTextDocument;
import com.sun.star.uno.UnoRuntime;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Requirement 4: styles of heading levels 1-3.
 *  - bold, starting with the paragraph indent, no hyphenation, kept with the next paragraph;
 *  - multilevel Arabic numbering 1, 1.1, 1.1.1 with no full stop after the number;
 *  - level-1 headings start on a new page;
 *  - a full stop at the end of the heading, and a number typed by hand, are removed.
 *
 * Font, size and colour are also set (same as body text): the stock heading
 * styles use a sans-serif font, which would clash with Times New Roman text.
 */
public final class HeadingsStep implements FormattingStep {

    /**
     * A number typed by hand: "1 ", "1. ", "2.3 ", "4.1.2. ". Segments are limited to two
     * digits so that a heading such as "2024 год в цифрах" is not mistaken for a numbered one.
     */
    private static final Pattern MANUAL_NUMBER =
            Pattern.compile("^\\s*\\d{1,2}(?:\\.\\d{1,2})*\\.?[\\s\\u00A0]+");

    @Override
    public String titleKey() {
        return "step.headings";
    }

    @Override
    public void apply(FormattingContext ctx) throws Exception {
        XTextDocument doc = ctx.document();
        TitlePage titlePage = ctx.titlePage();

        for (int level = 0; level < StyleNames.HEADINGS.length; level++) {
            configureStyle(Styles.paragraphStyle(doc, StyleNames.HEADINGS[level]), level == 0);
        }
        configureNumbering(doc);
        cleanHeadingTexts(doc, titlePage);
    }

    private void configureStyle(XPropertySet style, boolean firstLevel) throws Exception {
        Typography.applyBaseFont(style);
        Typography.applyBold(style);

        style.setPropertyValue("ParaFirstLineIndent", Typography.FIRST_LINE_INDENT);
        style.setPropertyValue("ParaLeftMargin", 0);
        style.setPropertyValue("ParaIsHyphenation", Boolean.FALSE);
        // In the UNO API "ParaKeepTogether" is "keep with next paragraph".
        style.setPropertyValue("ParaKeepTogether", Boolean.TRUE);
        style.setPropertyValue("BreakType", firstLevel ? BreakType.PAGE_BEFORE : BreakType.NONE);
    }

    /** Chapter numbering (Tools > Chapter Numbering) for levels 1-3. */
    private void configureNumbering(XTextDocument doc) throws Exception {
        XChapterNumberingSupplier supplier = UnoRuntime.queryInterface(XChapterNumberingSupplier.class, doc);
        XIndexReplace rules = supplier.getChapterNumberingRules(); // the live rules: no commit needed

        for (int level = 0; level < StyleNames.HEADINGS.length; level++) {
            Map<String, Object> values = NumberingLevels.read(rules, level);
            // "1", "1.1", "1.1.1": no final dot, even if the document came with one ("1.")
            NumberingLevels.setMultilevelNumber(values, level);
            values.put("HeadingStyleName", StyleNames.HEADINGS[level]);
            // The number starts at the paragraph indent; continuation lines go to the margin.
            NumberingLevels.setParagraphIndent(values);
            NumberingLevels.write(rules, level, values);
        }
    }

    private void cleanHeadingTexts(XTextDocument doc, TitlePage titlePage) throws Exception {
        for (Paragraph p : Paragraph.topLevel(doc)) {
            if (titlePage.contains(p.range()) || !StyleNames.isHeadingStyle(p.styleName())) {
                continue;
            }
            // The number goes first: a manual "1." must not leave a stray full stop behind.
            Matcher m = MANUAL_NUMBER.matcher(p.text());
            if (m.find()) {
                p.removeLeading(m.end());
            }
            p.stripTrailingPeriod();
        }
    }
}
