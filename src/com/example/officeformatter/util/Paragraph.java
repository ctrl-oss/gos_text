package com.example.officeformatter.util;

import com.sun.star.beans.PropertyState;
import com.sun.star.beans.XPropertySet;
import com.sun.star.beans.XPropertyState;
import com.sun.star.container.XEnumeration;
import com.sun.star.container.XEnumerationAccess;
import com.sun.star.container.XNameContainer;
import com.sun.star.container.XNamed;
import com.sun.star.lang.XServiceInfo;
import com.sun.star.style.XStyle;
import com.sun.star.text.XText;
import com.sun.star.text.XTextCursor;
import com.sun.star.text.XTextDocument;
import com.sun.star.text.XTextRange;
import com.sun.star.uno.UnoRuntime;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Thin wrapper around a Writer paragraph with the operations the steps need.
 * Only top-level paragraphs are listed: text inside tables, frames, headers,
 * footers and footnotes is deliberately left alone.
 */
public final class Paragraph {

    /**
     * A number or list label typed by hand at the start of a paragraph: "1", "2.3", "4.1.2.",
     * "5)", or a letter with a bracket as in "а)".
     */
    private static final Pattern LEADING_NUMBER =
            Pattern.compile("^\\s*(?:\\d+(?:\\.\\d+)*[.)]?|\\p{L}\\))(?:\\s|$)");

    /** "Таблица 1 – ...", "Рисунок 2 – ...": captions are laid out by their own rules. */
    private static final Pattern CAPTION = Pattern.compile(
            "^\\s*(?:Таблица|Рисунок|Рис\\.|Схема|Диаграмма|Table|Figure)\\s+\\S",
            Pattern.CASE_INSENSITIVE);

    /** The name of an automatic paragraph style, as Writer makes them: "P14", "Table1". */
    private static final Pattern AUTOMATIC_STYLE = Pattern.compile("[A-Za-z]+\\d+");

    /** Emphasis that survives a change of paragraph style (see setStyleKeepingEmphasis). */
    private static final String[] EMPHASIS = {
            "CharWeight", "CharWeightAsian", "CharWeightComplex",
            "CharPosture", "CharPostureAsian", "CharPostureComplex",
            "CharUnderline", "CharStrikeout", "CharEscapement", "CharEscapementHeight"
    };

    private final XTextRange range;
    private final XPropertySet props;
    private final XPropertySet own;
    /** The document, to look a style up by name; null when the paragraph was not taken from one. */
    private final XTextDocument doc;

    private Paragraph(XTextRange range, XPropertySet props, XTextDocument doc) {
        this.range = range;
        this.props = props;
        this.own = props;
        this.doc = doc;
    }

    /** A paragraph known by a position in it, as a text cursor is. */
    public static Paragraph at(XTextDocument doc, XTextRange position) {
        return new Paragraph(position,
                UnoRuntime.queryInterface(XPropertySet.class, position), doc);
    }

    /**
     * A paragraph of a cell — of a listing table, or of any table — needed by a caller that has the
     * element of a cell's enumeration. The document is passed in because a cell's text holds no
     * reference back to it.
     */
    /**
     * The paragraph an element of a text enumeration is, or null where the element is not one: a
     * table, a frame, a text section. The caller reads a list of elements that hold both, and the
     * question "is this a paragraph" is asked the same way of every one of them.
     */
    public static Paragraph inCellOrNull(Object element, XTextDocument doc) {
        XServiceInfo info = UnoRuntime.queryInterface(XServiceInfo.class, element);
        if (info == null || !info.supportsService("com.sun.star.text.Paragraph")) {
            return null;
        }
        return inCell(element, doc);
    }

    public static Paragraph inCell(Object element, XTextDocument doc) {
        XPropertySet props = UnoRuntime.queryInterface(XPropertySet.class, element);
        return new Paragraph(UnoRuntime.queryInterface(XTextRange.class, element), props, doc);
    }

    /** Snapshot of all top-level paragraphs, safe to modify while iterating over the result. */
    public static List<Paragraph> topLevel(XTextDocument doc) throws Exception {
        List<Paragraph> result = new ArrayList<Paragraph>();
        for (Paragraph p : topLevelSequence(doc)) {
            if (p != null) {
                result.add(p);
            }
        }
        return result;
    }

    /**
     * Like topLevel, but a text table (or any other non-paragraph element) appears as null, so
     * that a caller can tell whether two paragraphs are really neighbours.
     */
    public static List<Paragraph> topLevelSequence(XTextDocument doc) throws Exception {
        XEnumerationAccess access = UnoRuntime.queryInterface(XEnumerationAccess.class, doc.getText());
        XEnumeration enumeration = access.createEnumeration();
        List<Paragraph> result = new ArrayList<Paragraph>();
        while (enumeration.hasMoreElements()) {
            Object element = enumeration.nextElement();
            XServiceInfo info = UnoRuntime.queryInterface(XServiceInfo.class, element);
            if (info == null || !info.supportsService("com.sun.star.text.Paragraph")) {
                result.add(null); // a table or the like
                continue;
            }
            result.add(new Paragraph(
                    UnoRuntime.queryInterface(XTextRange.class, element),
                    UnoRuntime.queryInterface(XPropertySet.class, element), doc));
        }
        return result;
    }

    public XTextRange range() {
        return range;
    }

    /** The paragraph's properties. */
    public XPropertySet own() {
        return own;
    }

    public String text() {
        return range.getString();
    }

    /**
     * The name the document stores for the paragraph style of the paragraph. That is not always
     * the name of the style the author applied: Writer writes any change of a paragraph that is
     * not a whole-paragraph change of style into an automatic style of its own ({@code P14}, made
     * from {@code Листинг}), and the paragraph carries the name of that automatic style, never
     * the name of the one it was made from. Use {@link #hasStyle} to test the style the author
     * knows.
     */
    public String styleName() throws Exception {
        return (String) props.getPropertyValue("ParaStyleName");
    }

    /**
     * True if the style of the paragraph is one the document made by itself, an automatic style:
     * Writer gives a paragraph one as soon as anything but its style is changed on it, so that
     * the change does not reach the other paragraphs of the style. Such a style is named after
     * the style it was made from ({@code P14} from {@code Листинг}), but its parent may be either
     * that style or the default one it derives from; only the name tells.
     */
    public boolean hasAutomaticStyle() throws Exception {
        String name = styleName();
        return name != null && isAutomaticStyle(name);
    }

    /**
     * The style the paragraph is of, with the automatic styles Writer makes looked through: the
     * first style that is a style of the document rather than one made on the spot. A style's
     * parent is the style it derives from ({@code Листинг} derives from {@code Standard}), not
     * the style the author applied, so the walk stops there.
     */
    public String appliedStyle() throws Exception {
        String name = styleName();
        for (int guard = 0; guard < 32 && name != null; guard++) {
            if (!isAutomaticStyle(name)) {
                return name;
            }
            XStyle style = asStyle(name);
            String parent = style == null ? null : style.getParentStyle();
            if (parent == null || parent.isEmpty() || parent.equals(name)) {
                return name;
            }
            name = parent;
        }
        return name;
    }

    /** True for the name of an automatic style, as Writer makes them: "P14", "Table1". */
    private boolean isAutomaticStyle(String name) throws Exception {
        XStyle style = asStyle(name);
        if (style == null) {
            return false;
        }
        XNamed named = UnoRuntime.queryInterface(XNamed.class, style);
        return named != null && AUTOMATIC_STYLE.matcher(named.getName()).matches();
    }

    /**
     * True if the paragraph is of that style, or of a style made from it, or of an automatic
     * style made from either: the name a step knows, whatever the document made of it.
     */
    public boolean hasStyle(String styleName) throws Exception {
        if (styleName == null) {
            return false;
        }
        String name = styleName();
        for (int guard = 0; guard < 32 && name != null; guard++) {
            if (styleName.equals(name)) {
                return true;
            }
            XStyle style = asStyle(name);
            String parent = style == null ? null : style.getParentStyle();
            if (parent == null || parent.isEmpty() || parent.equals(name)) {
                return false;
            }
            name = parent;
        }
        return false;
    }

    /** The paragraph style of that name in the document, or null if it cannot be found. */
    private XStyle asStyle(String name) {
        try {
            if (doc == null) {
                return null;
            }
            XNameContainer styles = Styles.family(doc, "ParagraphStyles");
            if (styles == null || !styles.hasByName(name)) {
                return null;
            }
            return UnoRuntime.queryInterface(XStyle.class, styles.getByName(name));
        } catch (Exception notAStyle) {
            return null; // a property set that is not of a document: report the name as it is
        }
    }

    /** The name the document stores, without looking through the automatic styles. */
    public String rawStyleName() throws Exception {
        return (String) props.getPropertyValue("ParaStyleName");
    }

    public void setStyle(String styleName) throws Exception {
        props.setPropertyValue("ParaStyleName", styleName);
    }

    /**
     * Assigning a paragraph style through the API also wipes direct character formatting that
     * covers the whole paragraph (whole-paragraph bold, italic, underline...). This variant
     * puts back the emphasis the paragraph had, so only what the caller intends to reset
     * (font, size, colour) is lost.
     *
     * "Had" is decided by value, not by property state: for a cursor over a whole paragraph
     * getPropertyState reports DEFAULT_VALUE even for formatting that was set directly.
     * Emphasis that varies within the paragraph is left to the run-level formatting.
     */
    public void setStyleKeepingEmphasis(String styleName) throws Exception {
        XTextCursor before = cursorOverParagraph();
        XPropertyState state = UnoRuntime.queryInterface(XPropertyState.class, before);
        XPropertySet values = UnoRuntime.queryInterface(XPropertySet.class, before);
        Map<String, Object> kept = new LinkedHashMap<String, Object>();
        for (String name : EMPHASIS) {
            if (state.getPropertyState(name) == PropertyState.AMBIGUOUS_VALUE) {
                continue;
            }
            Object value = values.getPropertyValue(name);
            if (!isNeutral(name, value)) {
                kept.put(name, value);
            }
        }

        setStyle(styleName);

        XPropertySet after = UnoRuntime.queryInterface(XPropertySet.class, cursorOverParagraph());
        // The keys are walked rather than the entries: the compiler this is built with here has
        // no Map.Entry, and the order of a key set is the order of its entries.
        for (String name : kept.keySet()) {
            after.setPropertyValue(name, kept.get(name));
        }
    }

    /** True for "no emphasis": normal weight, upright, no underline/strike-out, no super/subscript. */
    private static boolean isNeutral(String name, Object value) {
        if (value instanceof com.sun.star.uno.Enum) {
            return ((com.sun.star.uno.Enum) value).getValue() == 0; // FontSlant.NONE
        }
        if (value instanceof Number) {
            float v = ((Number) value).floatValue();
            if (name.startsWith("CharWeight")) {
                return v <= com.sun.star.awt.FontWeight.NORMAL;
            }
            if (name.equals("CharEscapementHeight")) {
                return v == 100f;
            }
            return v == 0f; // underline, strike-out, escapement: 0 is "none"
        }
        return value == null;
    }

    public void setProperty(String name, Object value) throws Exception {
        props.setPropertyValue(name, value);
    }

    /** Effective paragraph alignment as the numeric value of com.sun.star.style.ParagraphAdjust. */
    public int adjust() throws Exception {
        Object value = props.getPropertyValue("ParaAdjust");
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof com.sun.star.uno.Enum) {
            return ((com.sun.star.uno.Enum) value).getValue();
        }
        return -1;
    }

    /** True if the paragraph belongs to a list (bullets, numbering, chapter numbering). */
    public boolean isInList() {
        try {
            Object listId = props.getPropertyValue("ListId");
            return listId instanceof String && !((String) listId).isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    public boolean hasLeadingNumber() {
        return LEADING_NUMBER.matcher(text()).find();
    }

    public boolean isCaptionLike() {
        return CAPTION.matcher(text()).find();
    }

    /** True if every character of the paragraph is bold (mixed formatting counts as false). */
    public boolean isEntirelyBold() throws Exception {
        XTextCursor cursor = cursorOverParagraph();
        XPropertyState state = UnoRuntime.queryInterface(XPropertyState.class, cursor);
        if (state.getPropertyState("CharWeight") == PropertyState.AMBIGUOUS_VALUE) {
            return false;
        }
        XPropertySet cursorProps = UnoRuntime.queryInterface(XPropertySet.class, cursor);
        Object weight = cursorProps.getPropertyValue("CharWeight");
        return weight instanceof Number
                && ((Number) weight).floatValue() >= com.sun.star.awt.FontWeight.BOLD;
    }

    /**
     * Removes direct (manual) formatting for the given properties, over the whole
     * paragraph including formatting applied to individual runs of text.
     * What the paragraph style says then shows through.
     */
    public void resetDirectFormatting(String... propertyNames) throws Exception {
        XPropertyState state = UnoRuntime.queryInterface(XPropertyState.class, cursorOverParagraph());
        // Most paragraphs carry nothing of most of these properties, and a property set to its
        // default is what it already is: setting it again is a call into Writer that changes
        // nothing. The states of all of them come in one call, and only the ones the paragraph
        // sets itself are set back. On a document of several hundred listing lines this is the
        // difference between some twenty-five thousand calls and a few hundred. A null state is
        // not taken for a default: the property is set back, as it was before the states were
        // asked for at all.
        PropertyState[] states;
        try {
            states = state.getPropertyStates(propertyNames);
        } catch (Exception e) {
            states = null;   // the states are not to be had: every property is set back
        }
        for (int i = 0; i < propertyNames.length; i++) {
            // Only a property that is DEFAULT_VALUE has nothing to be reset from: its value comes
            // from the style, and setting it to its default is a call into Writer that changes
            // nothing. Resetting never loses what the style says — it takes away the value the
            // characters carry themselves, and the style's value shows through again.
            //
            // AMBIGUOUS_VALUE is not the same as "nothing here": it means the characters of the
            // range do not agree on a value, which is what a line coloured in part looks like (the
            // first word in red, the rest black). Every one of those characters carries a value of
            // its own, and setPropertyToDefault takes them all away in one call — so skipping the
            // ambiguous properties was leaving exactly the half-coloured line coloured, which is
            // what the user reported of the first line of the third listing.
            if (states != null && PropertyState.DEFAULT_VALUE.equals(states[i])) {
                continue;
            }
            try {
                state.setPropertyToDefault(propertyNames[i]);
            } catch (Exception e) {
                // a property this paragraph does not have: there is nothing to reset
            }
        }
    }

    /** Deletes the first {@code count} characters. */
    public void removeLeading(int count) throws Exception {
        if (count <= 0) {
            return;
        }
        XTextCursor cursor = range.getText().createTextCursorByRange(range.getStart());
        cursor.goRight((short) count, true);
        cursor.setString("");
    }

    /** Deletes the last {@code count} characters. */
    public void removeTrailing(int count) throws Exception {
        if (count <= 0) {
            return;
        }
        XTextCursor cursor = range.getText().createTextCursorByRange(range.getEnd());
        cursor.goLeft((short) count, true);
        cursor.setString("");
    }

    /** Removes a full stop (and any whitespace around it) at the end of the paragraph text. */
    public boolean stripTrailingPeriod() throws Exception {
        String text = text();
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == '.' || Character.isWhitespace(text.charAt(end - 1)))) {
            end--;
        }
        if (end == text.length()) {
            return false;
        }
        // Only act if a period was actually there; trailing blanks alone are not our business.
        if (text.substring(end).indexOf('.') < 0) {
            return false;
        }
        removeTrailing(text.length() - end);
        return true;
    }

    // ---- lists ----

    /** Name of the list style the paragraph uses, or "" if it is in no named list. */
    public String listStyleName() throws Exception {
        Object name = props.getPropertyValue("NumberingStyleName");
        return name instanceof String ? (String) name : "";
    }

    public String listId() throws Exception {
        Object id = props.getPropertyValue("ListId");
        return id instanceof String ? (String) id : "";
    }

    /** Zero-based level of the paragraph in its list. */
    public int listLevel() throws Exception {
        Object level = props.getPropertyValue("NumberingLevel");
        return level instanceof Number ? ((Number) level).intValue() : 0;
    }

    /** Puts the paragraph in the list of the given list style, at the top level. */
    public void joinList(String listStyleName, boolean restartNumbering) throws Exception {
        props.setPropertyValue("NumberingStyleName", listStyleName);
        props.setPropertyValue("NumberingLevel", Short.valueOf((short) 0));
        if (restartNumbering) {
            restartNumbering();
        }
    }

    /**
     * Puts the paragraph into a particular list instance. The shared ID joins separated list
     * blocks back to the same numbering sequence; a later item also clears any old restart flag.
     */
    public void joinList(String listStyleName, String listId, boolean restartNumbering) throws Exception {
        props.setPropertyValue("NumberingStyleName", listStyleName);
        props.setPropertyValue("NumberingLevel", Short.valueOf((short) 0));
        if (listId != null && !listId.isEmpty()) {
            props.setPropertyValue("ListId", listId);
        }
        if (restartNumbering) {
            restartNumbering();
        } else {
            unpinNumber();
        }
    }

    /** Numbering starts again at 1 from this paragraph, at its own level. */
    public void restartNumbering() throws Exception {
        pinNumber(1);
    }

    /** The list shows {@code value} at this item, and carries on from it. */
    public void pinNumber(int value) throws Exception {
        props.setPropertyValue("ParaIsNumberingRestart", Boolean.TRUE);
        props.setPropertyValue("NumberingStartValue", Short.valueOf((short) value));
    }

    /** Undoes pinNumber: the item takes the next number in the list. */
    public void unpinNumber() throws Exception {
        props.setPropertyValue("ParaIsNumberingRestart", Boolean.FALSE);
    }

    public boolean isNumberPinned() throws Exception {
        Object flag = props.getPropertyValue("ParaIsNumberingRestart");
        return flag instanceof Boolean && ((Boolean) flag).booleanValue();
    }

    /** The pinned number; only meaningful if isNumberPinned(). */
    public int pinnedNumber() throws Exception {
        Object value = props.getPropertyValue("NumberingStartValue");
        return value instanceof Number ? ((Number) value).intValue() : -1;
    }

    // ---- marking ----

    /**
     * Applies a character style to {@code length} characters starting at {@code start}. The
     * characters found there must be {@code expected}; if the paragraph holds anything that is not
     * plain text before that point (a footnote anchor, a field) the offsets may not line up, and
     * then nothing is done.
     */
    public boolean applyCharacterStyle(int start, int length, String expected, String styleName) throws Exception {
        XTextCursor cursor = range.getText().createTextCursorByRange(range.getStart());
        moveRight(cursor, start, false);
        moveRight(cursor, length, true);
        if (!expected.equals(cursor.getString())) {
            return false;
        }
        UnoRuntime.queryInterface(XPropertySet.class, cursor).setPropertyValue("CharStyleName", styleName);
        return true;
    }

    /**
     * Removes every character style from the paragraph: the characters are left with what the
     * style of the paragraph says, and nothing else.
     */
    public void clearCharacterStyles() throws Exception {
        XEnumerationAccess access = UnoRuntime.queryInterface(XEnumerationAccess.class, range);
        if (access == null) {
            return;
        }
        List<XTextRange> styled = new ArrayList<XTextRange>();
        XEnumeration portions = access.createEnumeration();
        while (portions.hasMoreElements()) {
            Object portion = portions.nextElement();
            try {
                XPropertySet portionProps = UnoRuntime.queryInterface(XPropertySet.class, portion);
                Object name = portionProps.getPropertyValue("CharStyleName");
                if (name instanceof String && !((String) name).isEmpty()) {
                    styled.add(UnoRuntime.queryInterface(XTextRange.class, portion));
                }
            } catch (Exception notATextPortion) {
                // frames, fields and the like have no character style: skip them
            }
        }
        for (XTextRange portion : styled) {
            XTextCursor cursor = range.getText().createTextCursorByRange(portion);
            UnoRuntime.queryInterface(XPropertyState.class, cursor).setPropertyToDefault("CharStyleName");
        }
        // a character style on the paragraph itself, which no portion reports
        try {
            XPropertyState state = UnoRuntime.queryInterface(XPropertyState.class, props);
            Object name = props.getPropertyValue("CharStyleName");
            if (state != null && name instanceof String && !((String) name).isEmpty()) {
                state.setPropertyToDefault("CharStyleName");
            }
        } catch (Exception noSuchProperty) {
            // the paragraph itself carries none
        }
    }

    /** Removes the character style from every part of the paragraph that has it. */
    public void clearCharacterStyle(String styleName) throws Exception {
        XEnumerationAccess access = UnoRuntime.queryInterface(XEnumerationAccess.class, range);
        if (access == null) {
            return;
        }
        List<XTextRange> marked = new ArrayList<XTextRange>();
        XEnumeration portions = access.createEnumeration();
        while (portions.hasMoreElements()) {
            Object portion = portions.nextElement();
            try {
                XPropertySet portionProps = UnoRuntime.queryInterface(XPropertySet.class, portion);
                if (styleName.equals(portionProps.getPropertyValue("CharStyleName"))) {
                    marked.add(UnoRuntime.queryInterface(XTextRange.class, portion));
                }
            } catch (Exception notATextPortion) {
                // frames, fields and the like have no character style: skip them
            }
        }
        for (XTextRange portion : marked) {
            XTextCursor cursor = range.getText().createTextCursorByRange(portion);
            // setPropertyValue("CharStyleName", "") is refused; resetting to default works
            UnoRuntime.queryInterface(XPropertyState.class, cursor).setPropertyToDefault("CharStyleName");
        }
    }

    /** Moves a cursor right by {@code count} characters; the API takes a short, so long runs are made in steps. */
    public static void moveRight(XTextCursor cursor, int count, boolean expand) {
        while (count > 0) {
            short step = (short) Math.min(count, 30000);
            cursor.goRight(step, expand);
            count -= step;
        }
    }

    // ---- text ----

    /** Replaces the first {@code count} characters with {@code replacement}. */
    public void replaceLeading(int count, String replacement) {
        XTextCursor cursor = range.getText().createTextCursorByRange(range.getStart());
        cursor.goRight((short) count, true);
        cursor.setString(replacement);
    }

    private XTextCursor cursorOverParagraph() {
        XText text = range.getText();
        return text.createTextCursorByRange(range);
    }
}
