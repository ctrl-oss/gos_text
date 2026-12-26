package com.example.officeformatter.util;

/**
 * The Russian letters used to label list items and appendices: the alphabet without
 * ё, з, й, о, ч, ъ, ы, ь (25 letters).
 *
 * LibreOffice has no way to define a custom alphabet for numbering. Its own Russian lettering is
 * а б в г д е ж з и к л м н о п р с т у ф х ц ч ш щ ы э ю я, which contains four letters that
 * GOST leaves out (з, о, ч, ы). Lists therefore use the built-in lettering, and the items
 * where the sequence must jump over a letter are pinned to the right number (see
 * {@link #numberingPosition}).
 */
public final class RussianAlphabet {

    /** The letters, in the order of LibreOffice's built-in Russian lettering. */
    private static final String NATIVE = "абвгдежзиклмнопрстуфхцчшщыэюя";
    /** The letters GOST allows, in order. */
    private static final String GOST = "абвгдежиклмнпрстуфхцшщэюя";

    private RussianAlphabet() {
    }

    public static int size() {
        return GOST.length();
    }

    /** Letter for a zero-based index: 0 = а, 1 = б ... 24 = я. */
    public static char letter(int index, boolean upperCase) {
        char c = GOST.charAt(index);
        return upperCase ? Character.toUpperCase(c) : c;
    }

    /**
     * The number that LibreOffice's built-in Russian lettering must show so that the list item with
     * the given zero-based position in the list gets its GOST letter: 0 -> 1 (а), 7 -> 9 (и),
     * 12 -> 15 (п). Beyond the 25th letter the numbering simply carries on.
     */
    public static int numberingPosition(int index) {
        if (index < GOST.length()) {
            return NATIVE.indexOf(GOST.charAt(index)) + 1;
        }
        return NATIVE.indexOf(GOST.charAt(GOST.length() - 1)) + 1 + (index - GOST.length() + 1);
    }

    /**
     * Designation of the appendix with the given zero-based position: А, Б, В ... Я. When the
     * letters run out, Arabic numerals are used (1, 2 ...), which GOST 7.32 allows.
     */
    public static String appendixDesignation(int index) {
        if (index < GOST.length()) {
            return String.valueOf(letter(index, true));
        }
        return String.valueOf(index - GOST.length() + 1);
    }
}
