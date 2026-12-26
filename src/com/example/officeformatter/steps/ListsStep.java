package com.example.officeformatter.steps;

import com.example.officeformatter.FormattingContext;
import com.example.officeformatter.FormattingStep;
import com.example.officeformatter.util.BodyText;
import com.example.officeformatter.util.DirectFormatting;
import com.example.officeformatter.util.NumberingLevels;
import com.example.officeformatter.util.Paragraph;
import com.example.officeformatter.util.RussianAlphabet;
import com.example.officeformatter.util.StyleNames;
import com.example.officeformatter.util.Styles;
import com.example.officeformatter.util.TitlePage;
import com.sun.star.beans.XPropertySet;
import com.sun.star.container.XIndexReplace;
import com.sun.star.container.XNameContainer;
import com.sun.star.style.NumberingType;
import com.sun.star.text.XTextDocument;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Requirement 6: lists.
 *  - bulleted lists get the marker "—" (em dash);
 *  - numbered lists get Arabic digits with a bracket: "1)", "2)";
 *  - lettered lists get lowercase Russian letters with a bracket, starting with "а" and without
 *    ё, з, й, о, ч, ъ, ы, ь: "а)", "б)", "в)", "г)", "д)", "е)", "ж)", "и)", "к)" ...;
 *  - every list item starts at the paragraph indent (the marker is at 1.25 cm, wrapped lines
 *    go back to the margin).
 *
 * All lists stay real lists: they keep numbering themselves when items are added or removed.
 * The kind of a list is read from the numbering type of the item's level in its list style
 * (bullet / Arabic / any letter type); other types (Roman numerals ...) are left alone. The
 * list style is edited, so every item follows.
 *
 * Letters. LibreOffice cannot define an alphabet of its own; its Russian lettering is
 * а б в г д е ж з и к л м н о п р с т у ф х ц ч ш щ ы э ю я. Lettered levels therefore use that
 * built-in lettering, and the items where it would show з, о, ч or ы are pinned to the number of
 * the letter GOST wants (the 8th item to "и", the 13th to "п", and so on: see
 * RussianAlphabet.numberingPosition). Pins are recomputed on every run, so after items are
 * added, removed or moved, running this step again puts the right letters back. An item whose
 * numbering was restarted at 1 by hand starts a new lettered list.
 *
 * A custom list style "Перечисление ГОСТ" (dash, then letters, then digits, as GOST 2.105
 * nests them) is created for new lists; apply it from the Styles sidebar, and run this step to
 * correct the letters after the 7th item.
 *
 * Not touched: headings and chapter numbering, the list of references (SourcesStep owns it), lists
 * inside tables, frames, headers and footnotes, and lists without a named list style.
 * List items are moved to "Body Text" so that their font, size and spacing match the main text.
 */
public final class ListsStep implements FormattingStep {

    private static final int MAX_LEVELS = 10;

    private enum Kind { BULLET, NUMBERED, LETTERED, OTHER }

    /**
     * How far each level of a list sits inside the one above it.
     *
     * {@link #NO_SUB_LEVEL}: every level at the paragraph indent, so a second-level item begins
     * where a first-level one does. That is the step's behaviour from the beginning and the one
     * "Apply all" uses: the project's requirements do not ask for an indent on a sub-level, and a
     * sub-list is numbered and lettered by the level, not placed by it.
     *
     * 0.625 cm is half the tab stop the documents use, for a document whose sub-levels are tabbed
     * in and whose list has to stay inside a narrower block of text.
     */
    public enum LevelIndent {
        /** No sub-list indent: every level at the paragraph indent. */
        NO_SUB_LEVEL(-1),
        /** Half a tab stop: 0.625 cm per level. */
        HALF(com.example.officeformatter.util.Typography.checkedStep(
                com.example.officeformatter.util.Units.mm(6.25))),
        /** A tab stop: 1.25 cm per level. */
        TAB(com.example.officeformatter.util.Typography.LIST_LEVEL_STEP);

        /** How far one level sits inside the one above it, in hundredths of a millimetre. */
        public final int step;

        LevelIndent(int step) {
            this.step = step;
        }
    }

    /** The indent this run gives the levels of a list. */
    private final LevelIndent levelIndent;

    public ListsStep() {
        this(LevelIndent.NO_SUB_LEVEL);
    }

    public ListsStep(LevelIndent levelIndent) {
        this.levelIndent = levelIndent;
    }

    @Override
    public String titleKey() {
        if (levelIndent == LevelIndent.HALF) {
            return "step.listsIndentHalf";
        }
        if (levelIndent == LevelIndent.TAB) {
            return "step.listsIndentTab";
        }
        return "step.lists";
    }

    @Override
    public void apply(FormattingContext ctx) throws Exception {
        XTextDocument doc = ctx.document();
        TitlePage titlePage = ctx.titlePage();

        createGostListStyle(doc);

        List<Paragraph> items = new ArrayList<Paragraph>();
        for (Paragraph p : Paragraph.topLevel(doc)) {
            if (!titlePage.contains(p.range()) && isListItemToFormat(p)) {
                items.add(p);
            }
        }

        // Every distinct list style is formatted once.
        Map<String, short[]> typesByStyle = new HashMap<String, short[]>();
        for (Paragraph p : items) {
            String styleName = p.listStyleName();
            if (!typesByStyle.containsKey(styleName)) {
                typesByStyle.put(styleName, formatListStyle(doc, styleName));
            }
        }

        Map<String, int[]> positions = new HashMap<String, int[]>(); // per list: items so far on each level
        for (Paragraph p : items) {
            int level = p.listLevel();
            int[] count = positionsOf(p.listId(), positions);
            for (int deeper = level + 1; deeper < MAX_LEVELS; deeper++) {
                count[deeper] = 0; // whatever the kind of this item, the sub-list below it starts afresh
            }

            Kind kind = kindOf(typesByStyle.get(p.listStyleName()), level);
            if (kind == Kind.OTHER) {
                continue;
            }
            // The body-text font on the item, and the indents left alone: they are the level's.
            BodyText.apply(p, DirectFormatting.LIST_ITEM);
            if (kind == Kind.LETTERED) {
                pinLetter(p, level, count);
            }
        }
    }

    /** Per list: how many items have been seen so far on each level. */
    private static int[] positionsOf(String listId, Map<String, int[]> positions) {
        int[] count = positions.get(listId);
        if (count == null) {
            count = new int[MAX_LEVELS];
            positions.put(listId, count);
        }
        return count;
    }

    /**
     * Makes the item show the GOST letter for its place in the list. The item is pinned only if
     * the list would show another letter on its own; a pin that is no longer needed is removed.
     */
    private void pinLetter(Paragraph p, int level, int[] count) throws Exception {
        boolean pinned = p.isNumberPinned();
        if (pinned && p.pinnedNumber() == 1) {
            // Numbering restarted at 1 by hand (or by the Restart Numbering command): a new list.
            count[level] = 0;
        }
        int index = count[level]++;

        int wanted = RussianAlphabet.numberingPosition(index);
        int natural = index == 0 ? 1 : RussianAlphabet.numberingPosition(index - 1) + 1;
        if (wanted != natural) {
            p.pinNumber(wanted);
        } else if (pinned && p.pinnedNumber() != 1) {
            p.unpinNumber(); // a pin of ours from an earlier run, no longer needed
        }
    }

    private boolean isListItemToFormat(Paragraph p) throws Exception {
        if (!p.isInList() || StyleNames.isHeadingLike(p.styleName())) {
            return false;
        }
        String listStyle = p.listStyleName();
        return !listStyle.isEmpty()
                && !StyleNames.LIST_SOURCES.equals(listStyle)
                && !StyleNames.LIST_OUTLINE.equals(listStyle);
    }

    /**
     * Applies the format to every bulleted, numbered and lettered level of the list style;
     * returns the level types as they were.
     */
    private short[] formatListStyle(XTextDocument doc, String styleName) throws Exception {
        XPropertySet style = Styles.numberingStyle(doc, styleName);
        XIndexReplace rules = NumberingLevels.rulesOf(style);
        short[] types = new short[MAX_LEVELS];

        for (int level = 0; level < MAX_LEVELS && level < rules.getCount(); level++) {
            Map<String, Object> values = NumberingLevels.read(rules, level);
            types[level] = NumberingLevels.numberingType(values);
            switch (classify(types[level])) {
                case BULLET:
                    NumberingLevels.setDashBullet(values);
                    break;
                case NUMBERED:
                    NumberingLevels.setPlainNumber(values, level, ")");
                    break;
                case LETTERED:
                    NumberingLevels.setRussianLetter(values, level);
                    break;
                default:
                    continue; // Roman numerals and the like are not ours
            }
            NumberingLevels.setParagraphIndent(values, level, levelIndent.step);
            NumberingLevels.write(rules, level, values);
        }
        NumberingLevels.commit(style, rules);
        return types;
    }

    /**
     * Creates the list style for new lists, if the document does not have it yet: levels 1, 2, 3
     * are "—", "а)", "1)", and the pattern repeats. An existing style is left as the user has it.
     */
    private void createGostListStyle(XTextDocument doc) throws Exception {
        XNameContainer styles = Styles.family(doc, "NumberingStyles");
        if (styles.hasByName(StyleNames.LIST_GOST)) {
            return;
        }
        XPropertySet style = Styles.getOrCreateNumberingStyle(doc, StyleNames.LIST_GOST);
        XIndexReplace rules = NumberingLevels.rulesOf(style);
        short[] pattern = { NumberingType.CHAR_SPECIAL, NumberingType.CHARS_CYRILLIC_LOWER_LETTER_RU,
                NumberingType.ARABIC };
        for (int level = 0; level < rules.getCount(); level++) {
            Map<String, Object> values = NumberingLevels.read(rules, level);
            values.put("NumberingType", Short.valueOf(pattern[level % pattern.length]));
            NumberingLevels.write(rules, level, values);
        }
        NumberingLevels.commit(style, rules);
        // Now give each level its marker and indent.
        formatListStyle(doc, StyleNames.LIST_GOST);
    }

    private static Kind kindOf(short[] types, int level) {
        return types != null && level >= 0 && level < types.length ? classify(types[level]) : Kind.OTHER;
    }

    private static Kind classify(short type) {
        switch (type) {
            case NumberingType.CHAR_SPECIAL:
            case NumberingType.BITMAP:
                return Kind.BULLET;
            case NumberingType.ARABIC:
                return Kind.NUMBERED;
            default:
                return isLetterType(type) ? Kind.LETTERED : Kind.OTHER;
        }
    }

    /** a, A, aa ... and the Cyrillic (Russian, Bulgarian, Serbian, Ukrainian) letter types. */
    private static boolean isLetterType(short type) {
        return type == NumberingType.CHARS_UPPER_LETTER
                || type == NumberingType.CHARS_LOWER_LETTER
                || type == NumberingType.CHARS_UPPER_LETTER_N
                || type == NumberingType.CHARS_LOWER_LETTER_N
                || (type >= NumberingType.CHARS_CYRILLIC_UPPER_LETTER_BG
                    && type <= NumberingType.CHARS_CYRILLIC_LOWER_LETTER_N_SR)
                || (type >= NumberingType.CHARS_CYRILLIC_UPPER_LETTER_UK
                    && type <= NumberingType.CHARS_CYRILLIC_LOWER_LETTER_N_UK);
    }
}
