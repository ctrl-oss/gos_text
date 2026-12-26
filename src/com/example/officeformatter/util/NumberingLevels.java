package com.example.officeformatter.util;

import com.sun.star.beans.PropertyState;
import com.sun.star.beans.PropertyValue;
import com.sun.star.beans.XPropertySet;
import com.sun.star.container.XIndexReplace;
import com.sun.star.style.NumberingType;
import com.sun.star.uno.AnyConverter;
import com.sun.star.uno.UnoRuntime;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads and writes the levels of a numbering definition (a list style, or the chapter numbering).
 * A level is a bag of named values; here it is a Map that is read, changed and written back.
 *
 * Two LibreOffice details matter:
 *  - a level has a "ListFormat" string (since LibreOffice 7.3, written "%1%." for "1.", "%1%.%2%"
 *    for "1.1", "%1%)" for "1)") which takes precedence over Prefix and Suffix. Both are set
 *    here, so the result is right with or without a Word-style suffix already in place;
 *  - the rules object a paragraph hands out is a copy. A list style must be changed through the
 *    style itself: read its rules, change a level, write the level back, then commit().
 */
public final class NumberingLevels {

    /** Values of com.sun.star.text.PositionAndSpaceMode / LabelFollow. */
    private static final short LABEL_ALIGNMENT = 1;
    private static final short LABEL_FOLLOWED_BY_SPACE = 1;

    public static final String DASH = "\u2014";

    private NumberingLevels() {
    }

    public static XIndexReplace rulesOf(XPropertySet listStyle) throws Exception {
        return UnoRuntime.queryInterface(XIndexReplace.class, listStyle.getPropertyValue("NumberingRules"));
    }

    /** Writes the changed rules back into the list style so that every paragraph using it follows. */
    public static void commit(XPropertySet listStyle, XIndexReplace rules) throws Exception {
        listStyle.setPropertyValue("NumberingRules", rules);
    }

    public static Map<String, Object> read(XIndexReplace rules, int level) throws Exception {
        PropertyValue[] values = (PropertyValue[]) AnyConverter.toArray(rules.getByIndex(level));
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        for (PropertyValue v : values) {
            map.put(v.Name, v.Value);
        }
        return map;
    }

    public static void write(XIndexReplace rules, int level, Map<String, Object> values) throws Exception {
        PropertyValue[] array = new PropertyValue[values.size()];
        int i = 0;
        for (String name : values.keySet()) {
            array[i++] = new PropertyValue(name, 0, values.get(name), PropertyState.DIRECT_VALUE);
        }
        rules.replaceByIndex(level, array);
    }

    public static short numberingType(Map<String, Object> level) {
        Object type = level.get("NumberingType");
        return type instanceof Number ? ((Number) type).shortValue() : NumberingType.NUMBER_NONE;
    }

    /** The label starts at the paragraph indent, one space follows it, and wrapped lines return to the margin. */
    public static void setParagraphIndent(Map<String, Object> level) {
        level.put("PositionAndSpaceMode", Short.valueOf(LABEL_ALIGNMENT));
        level.put("LabelFollowedBy", Short.valueOf(LABEL_FOLLOWED_BY_SPACE));
        level.put("IndentAt", Integer.valueOf(0));
        level.put("FirstLineIndent", Integer.valueOf(Typography.FIRST_LINE_INDENT));
    }

    /**
     * Gives a level its optional nested-list indent. The default step size of zero matches the
     * paragraph-indent layout; alternate menu commands can ask for a half or full tab stop per
     * level. The item text returns to the paragraph margin on wrapped lines.
     */
    public static void setParagraphIndent(Map<String, Object> level, int levelIndex, int step) {
        int indent = Typography.listIndent(levelIndex, step);
        level.put("PositionAndSpaceMode", Short.valueOf(LABEL_ALIGNMENT));
        level.put("LabelFollowedBy", Short.valueOf(LABEL_FOLLOWED_BY_SPACE));
        level.put("IndentAt", Integer.valueOf(indent));
        level.put("FirstLineIndent", Integer.valueOf(indent + Typography.FIRST_LINE_INDENT));
    }

    /** One number of this level alone, Arabic: "1)", "2)" or "1.", "2." depending on the suffix. */
    public static void setPlainNumber(Map<String, Object> level, int levelIndex, String suffix) {
        level.put("NumberingType", Short.valueOf(NumberingType.ARABIC));
        level.put("Prefix", "");
        level.put("Suffix", suffix);
        level.put("ParentNumbering", Short.valueOf((short) 1));
        level.put("StartWith", Short.valueOf((short) 1));
        level.put("CharStyleName", "");
        putListFormat(level, "%" + (levelIndex + 1) + "%" + suffix);
    }

    /** Numbers of this level and all above it joined by dots, no final dot: "1", "1.1", "1.1.1". */
    public static void setMultilevelNumber(Map<String, Object> level, int levelIndex) {
        StringBuilder format = new StringBuilder();
        for (int k = 1; k <= levelIndex + 1; k++) {
            if (k > 1) {
                format.append('.');
            }
            format.append('%').append(k).append('%');
        }
        level.put("NumberingType", Short.valueOf(NumberingType.ARABIC));
        level.put("Prefix", "");
        level.put("Suffix", "");
        level.put("ParentNumbering", Short.valueOf((short) (levelIndex + 1)));
        level.put("StartWith", Short.valueOf((short) 1));
        putListFormat(level, format.toString());
    }

    /**
     * Lower-case Russian letters with a bracket: "а)", "б)" ... LibreOffice's own sequence (it
     * includes з, о, ч, ы); the lettered items that must jump over a letter are pinned by ListsStep.
     */
    public static void setRussianLetter(Map<String, Object> level, int levelIndex) {
        level.put("NumberingType", Short.valueOf(NumberingType.CHARS_CYRILLIC_LOWER_LETTER_RU));
        level.put("Prefix", "");
        level.put("Suffix", ")");
        level.put("ParentNumbering", Short.valueOf((short) 1));
        level.put("StartWith", Short.valueOf((short) 1));
        level.put("CharStyleName", "");
        putListFormat(level, "%" + (levelIndex + 1) + "%)");
    }

    public static void setDashBullet(Map<String, Object> level) {
        level.put("NumberingType", Short.valueOf(NumberingType.CHAR_SPECIAL));
        level.put("BulletChar", DASH);
        level.put("Prefix", "");
        level.put("Suffix", "");
        level.put("CharStyleName", ""); // the default bullet style switches to a symbol font
    }

    /** Older LibreOffice versions have no ListFormat; then Prefix and Suffix alone are right. */
    private static void putListFormat(Map<String, Object> level, String format) {
        if (level.containsKey("ListFormat")) {
            level.put("ListFormat", format);
        }
    }
}
