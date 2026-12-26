package com.example.officeformatter.util;

/** UNO expresses page and paragraph geometry in 1/100 mm. */
public final class Units {

    private Units() {
    }

    public static int mm(double millimetres) {
        return (int) Math.round(millimetres * 100);
    }

    public static int cm(double centimetres) {
        return mm(centimetres * 10);
    }

    /**
     * The same length as the document will hold it.
     *
     * Writer keeps page and paragraph geometry in twips — a twentieth of a point, 1.7639 of our
     * hundredths of a millimetre — and converts a length it is given. An indent of 1.25 cm is
     * 1250 here and 1251 in the document, because 1250 / 1.7639 is 708.65 and a twip is not
     * divisible. Writing 1250 again on the next run "corrects" a value that is already right, and
     * the run that follows finds 1251 again: a change that can never be settled.
     *
     * So a length is compared in the units the document keeps it in. A difference smaller than
     * half a twip is not a difference the document can hold.
     */
    public static boolean sameLength(int a, int b) {
        return Math.abs(a - b) <= HALF_TWIP;
    }

    /** Half a twip in hundredths of a millimetre: the most two equal lengths can differ by. */
    private static final int HALF_TWIP = 1;

    /** True for a property the document keeps and reads back in twips. */
    public static boolean isTwipLength(String property) {
        return "FirstLineIndent".equals(property)
                || "IndentAt".equals(property)
                || "ParaFirstLineIndent".equals(property)
                || "ParaLeftMargin".equals(property)
                || "ParaRightMargin".equals(property)
                || "ParaTopMargin".equals(property)
                || "ParaBottomMargin".equals(property);
    }
}
