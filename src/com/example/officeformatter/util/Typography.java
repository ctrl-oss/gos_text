package com.example.officeformatter.util;

import com.sun.star.beans.XPropertySet;

/** Values shared by several steps, and the code that applies them. */
public final class Typography {

    public static final String FONT_NAME = "Times New Roman";
    public static final float FONT_SIZE_PT = 14f;
    public static final int FONT_COLOR = 0x000000;
    /** Paragraph indent, 1.25 cm. */
    public static final int FIRST_LINE_INDENT = Units.cm(1.25);

    /** How far one level of a list sits inside the one above it: a tab stop, as the documents use. */
    public static final int LIST_LEVEL_STEP = Units.cm(1.25);

    /**
     * The smallest a list level can be stepped in by, in hundredths of a millimetre: half a
     * centimetre. Below it the steps stop being distinguishable on the page.
     */
    public static final int LIST_LEVEL_STEP_MIN = Units.mm(5);

    /**
     * The indent of a list level, stepped in by {@code step}: the first level at the paragraph
     * indent — where the number of a first-level item belongs — and every level below it one step
     * further in.
     *
     * A negative step means what it did before the step was a choice: zero, every level at the
     * margin. That is the way the step has always run and the way "Apply all" runs it, because the
     * project's requirements do not call for an indent on a sub-level; it is kept as an option for
     * the documents that do have one.
     */
    public static int listIndent(int level, int step) {
        if (step <= 0 || level <= 0) {
            return 0;
        }
        return level * step;
    }

    /** The smallest step this will accept: half the tab stop, and never less than the minimum. */
    public static int checkedStep(int step) {
        return Math.max(step, LIST_LEVEL_STEP_MIN);
    }

    private Typography() {
    }

    /** Times New Roman, 14 pt, black: for Western, Asian and complex scripts. */
    public static void applyBaseFont(XPropertySet style) throws Exception {
        style.setPropertyValue("CharFontName", FONT_NAME);
        style.setPropertyValue("CharFontNameAsian", FONT_NAME);
        style.setPropertyValue("CharFontNameComplex", FONT_NAME);
        style.setPropertyValue("CharHeight", FONT_SIZE_PT);
        style.setPropertyValue("CharHeightAsian", FONT_SIZE_PT);
        style.setPropertyValue("CharHeightComplex", FONT_SIZE_PT);
        style.setPropertyValue("CharColor", FONT_COLOR);
    }

    public static void applyBold(XPropertySet style) throws Exception {
        style.setPropertyValue("CharWeight", com.sun.star.awt.FontWeight.BOLD);
        style.setPropertyValue("CharWeightAsian", com.sun.star.awt.FontWeight.BOLD);
        style.setPropertyValue("CharWeightComplex", com.sun.star.awt.FontWeight.BOLD);
    }
}
