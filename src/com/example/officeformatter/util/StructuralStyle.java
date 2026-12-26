package com.example.officeformatter.util;

import com.sun.star.awt.FontUnderline;
import com.sun.star.beans.XPropertySet;
import com.sun.star.style.BreakType;
import com.sun.star.style.CaseMap;
import com.sun.star.style.ParagraphAdjust;

/**
 * The look of a structural-element heading (INTRODUCTION, CONCLUSION ...): capital letters, bold,
 * centred, no number, starting a new page. Shared by StructuralHeadingsStep and ContentsStep, whose heading
 * СОДЕРЖАНИЕ looks the same but must stay out of the outline.
 */
public final class StructuralStyle {

    private StructuralStyle() {
    }

    /**
     * @param inOutline true: outline level 1, so the heading appears in the Navigator and in a
     *                  table of contents (without a number, because the style is not attached to
     *                  chapter numbering); false: outline level 0, not listed anywhere
     */
    public static void apply(XPropertySet style, boolean inOutline) throws Exception {
        Typography.applyBaseFont(style);
        Typography.applyBold(style);

        style.setPropertyValue("CharCaseMap", CaseMap.UPPERCASE);   // shown in capitals; the text itself is untouched
        style.setPropertyValue("CharUnderline", FontUnderline.NONE);
        style.setPropertyValue("ParaAdjust", ParagraphAdjust.CENTER);
        style.setPropertyValue("ParaFirstLineIndent", 0);
        style.setPropertyValue("ParaLeftMargin", 0);
        style.setPropertyValue("ParaRightMargin", 0);
        style.setPropertyValue("ParaIsHyphenation", Boolean.FALSE);
        style.setPropertyValue("ParaKeepTogether", Boolean.TRUE);   // keep with next paragraph
        style.setPropertyValue("BreakType", BreakType.PAGE_BEFORE);
        style.setPropertyValue("OutlineLevel", Short.valueOf((short) (inOutline ? 1 : 0)));
        style.setPropertyValue("FollowStyle", StyleNames.PARA_BODY);
    }
}
