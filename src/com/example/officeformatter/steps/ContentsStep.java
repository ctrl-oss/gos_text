package com.example.officeformatter.steps;

import com.example.officeformatter.FormattingContext;
import com.example.officeformatter.FormattingStep;
import com.example.officeformatter.util.DirectFormatting;
import com.example.officeformatter.util.Figures;
import com.example.officeformatter.util.Paragraph;
import com.example.officeformatter.util.StructuralHeadings;
import com.example.officeformatter.util.StructuralStyle;
import com.example.officeformatter.util.StyleNames;
import com.example.officeformatter.util.Styles;
import com.example.officeformatter.util.TitlePage;
import com.example.officeformatter.util.Typography;
import com.example.officeformatter.util.Units;
import com.sun.star.beans.PropertyState;
import com.sun.star.beans.PropertyValue;
import com.sun.star.beans.XPropertySet;
import com.sun.star.beans.XPropertyState;
import com.sun.star.container.XIndexAccess;
import com.sun.star.container.XIndexReplace;
import com.sun.star.lang.XMultiServiceFactory;
import com.sun.star.lang.XServiceInfo;
import com.sun.star.style.BreakType;
import com.sun.star.style.ParagraphAdjust;
import com.sun.star.text.ControlCharacter;
import com.sun.star.text.XDocumentIndex;
import com.sun.star.text.XDocumentIndexesSupplier;
import com.sun.star.text.XParagraphCursor;
import com.sun.star.text.XText;
import com.sun.star.text.XTextContent;
import com.sun.star.text.XTextCursor;
import com.sun.star.text.XTextDocument;
import com.sun.star.text.XTextRange;
import com.sun.star.text.XTextRangeCompare;
import com.sun.star.uno.UnoRuntime;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.SortedMap;

/**
 * The table of contents.
 *
 * After the structural heading СОДЕРЖАНИЕ a table of contents is created (or the document's
 * existing one is brought into the same form) listing all headings of levels 1-3 and the headings
 * of structural elements. Every entry is aligned to the left; its page number is aligned to the
 * right margin and joined to the entry by a dotted leader.
 *
 * Details:
 *  - the heading is found by its text (case and a final full stop ignored) and must be a structural
 *    heading, formatted by StructuralHeadingsStep or not yet. It is given the style "Заголовок содержания", which
 *    looks like any structural heading but has outline level 0, so the contents do not list
 *    themselves;
 *  - the entries come from the outline: Heading 1-3, structural headings, and manually numbered
 *    chapter/subsection paragraphs promoted to the corresponding outline level. The abstract title
 *    is explicitly excluded. The text of an entry is the text of the heading as typed, so a
 *    structural heading shows in the contents in the case it was written in (capitals are applied
 *    to the heading itself by its style);
 *  - sub-levels are indented by 0.5 cm each; the entries are in the document's font;
 *  - no index is created or refreshed unless at least one non-contents heading is on outline
 *    levels 1-3, so a document with no eligible entries gets no empty contents page.
 *
 * Updating the index can change pagination. "Apply all" prepares the index before listing
 * pagination, then refreshes only its generated page numbers afterwards. When running the passes
 * separately after editing, update the contents before and after listing pagination when listings
 * span pages.
 */
public final class ContentsStep implements FormattingStep {

    private static final String HEADING_TEXT = "содержание";
    private static final String ABSTRACT_HEADING_TEXT = "реферат";
    private static final int LEVELS = 3;
    private static final int LEVEL_INDENT = Units.cm(0.5);
    private static final int MAX_NUMBERED_HEADING_LENGTH = 180;
    private static final Pattern NUMBERED_SUBHEADING = Pattern.compile(
            "^\\s*(\\d{1,2}(?:\\.\\d{1,2}){1,2})\\.?[\\s\\u00A0]+\\S.*$");
    private static final Pattern NUMBERED_CHAPTER = Pattern.compile(
            "^\\s*\\d{1,2}\\.?[\\s\\u00A0]+\\S.*$");
    private static final Pattern APPENDIX_SUBHEADING = Pattern.compile(
            "^\\s*[А-ЯЁ]\\.(\\d{1,2}(?:\\.\\d{1,2})?)\\.?[\\s\\u00A0]+\\S.*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    @Override
    public String titleKey() {
        return "step.contents";
    }

    @Override
    public void apply(FormattingContext ctx) throws Exception {
        XTextDocument doc = ctx.document();
        TitlePage titlePage = ctx.titlePage();

        List<Paragraph> paragraphs = Paragraph.topLevel(doc);
        prepareOutlineLevels(paragraphs, titlePage);
        Paragraph heading = findHeading(paragraphs, titlePage);
        XDocumentIndex existing = findContentsIndex(doc);
        if (!hasOutlineEntries(paragraphs, heading)) {
            // An existing index may still contain entries from headings that are now excluded.
            if (existing != null) {
                configureIndex(UnoRuntime.queryInterface(XPropertySet.class, existing));
                existing.update();
            }
            return;
        }
        if (heading == null && existing == null) {
            return;
        }

        if (heading != null) {
            formatHeading(doc, heading);
        }
        configureEntryStyles(doc);

        // Trim before creating a new index: its initial section contains an empty paragraph, which
        // the cleanup could otherwise merge into a page-starting heading and detach the index.
        trimEmptyParagraphsBeforePageBreaks(doc, titlePage);

        XDocumentIndex index = existing != null ? existing : createAfter(doc, heading);
        configureIndex(UnoRuntime.queryInterface(XPropertySet.class, index));
        index.update();
    }

    /**
     * Refresh only the generated index after later layout-changing work, such as listing
     * pagination. The heading, styles, whitespace, and index structure were prepared by apply().
     */
    public void refresh(FormattingContext ctx) throws Exception {
        XTextDocument doc = ctx.document();
        List<Paragraph> paragraphs = Paragraph.topLevel(doc);
        prepareOutlineLevels(paragraphs, ctx.titlePage());
        XDocumentIndex index = findContentsIndex(doc);
        if (index != null) {
            index.update();
        }
    }

    private Paragraph findHeading(List<Paragraph> paragraphs, TitlePage titlePage) throws Exception {
        for (Paragraph p : paragraphs) {
            String text = normalizeHeading(p.text());
            if (text.equals(HEADING_TEXT) && StructuralHeadings.isStructural(p, titlePage)) {
                return p;
            }
        }
        return null;
    }

    /**
     * Makes the outline match the headings represented by the document's actual content. Older
     * Word documents often carry bold, manually numbered headings as ordinary paragraphs instead
     * of Writer heading styles; add those to the outline so the index keeps their hierarchy.
     * The abstract is a structural heading visually, but is never an entry in the table of contents.
     */
    private void prepareOutlineLevels(List<Paragraph> paragraphs, TitlePage titlePage)
            throws Exception {
        for (Paragraph paragraph : paragraphs) {
            String text = paragraph.text();
            String normalized = normalizeHeading(text);
            if (ABSTRACT_HEADING_TEXT.equals(normalized)) {
                setOutlineLevel(paragraph, 0);
                continue;
            }
            if (titlePage.contains(paragraph.range())) {
                continue;
            }
            if (paragraph.isInList() || text.length() > MAX_NUMBERED_HEADING_LENGTH) {
                continue;
            }

            Matcher subheading = NUMBERED_SUBHEADING.matcher(text);
            if (subheading.matches()) {
                int level = 1;
                String number = subheading.group(1);
                for (int i = 0; i < number.length(); i++) {
                    if (number.charAt(i) == '.') {
                        level++;
                    }
                }
                setOutlineLevel(paragraph, level);
                continue;
            }

            Matcher appendixSubheading = APPENDIX_SUBHEADING.matcher(text);
            if (appendixSubheading.matches()) {
                int level = 2;
                String number = appendixSubheading.group(1);
                for (int i = 0; i < number.length(); i++) {
                    if (number.charAt(i) == '.') {
                        level++;
                    }
                }
                setOutlineLevel(paragraph, level);
                continue;
            }

            // A single-number chapter is only inferred when it is visually heading-like.
            if (NUMBERED_CHAPTER.matcher(text).matches() && paragraph.isEntirelyBold()) {
                setOutlineLevel(paragraph, 1);
            }
        }
    }

    private String normalizeHeading(String text) {
        return text.trim().toLowerCase(Locale.ROOT).replaceAll("[.\\s\\u00A0]+$", "");
    }

    private void setOutlineLevel(Paragraph paragraph, int level) throws Exception {
        Object current = paragraph.own().getPropertyValue("OutlineLevel");
        if (!(current instanceof Number) || ((Number) current).intValue() != level) {
            paragraph.own().setPropertyValue("OutlineLevel", Short.valueOf((short) level));
        }
    }

    /**
     * A contents index with no entries is not useful, and Writer cannot refresh a detached
     * index. Check the outline first so a document with no eligible entries never creates or
     * updates one. The contents title is excluded because StructuralHeadingsStep may already have given it
     * outline level 1.
     */
    private boolean hasOutlineEntries(List<Paragraph> paragraphs, Paragraph contentsHeading)
            throws Exception {
        for (Paragraph paragraph : paragraphs) {
            if (paragraph == contentsHeading) {
                continue;
            }
            Object level = paragraph.own().getPropertyValue("OutlineLevel");
            if (level instanceof Number) {
                int value = ((Number) level).intValue();
                if (value > 0 && value <= LEVELS) {
                    return true;
                }
            }
        }
        return false;
    }

    private XDocumentIndex findContentsIndex(XTextDocument doc) throws Exception {
        XDocumentIndexesSupplier supplier = UnoRuntime.queryInterface(XDocumentIndexesSupplier.class, doc);
        XIndexAccess indexes = supplier.getDocumentIndexes();
        for (int i = 0; i < indexes.getCount(); i++) {
            Object index = indexes.getByIndex(i);
            XServiceInfo info = UnoRuntime.queryInterface(XServiceInfo.class, index);
            if (info != null && info.supportsService("com.sun.star.text.ContentIndex")) {
                return UnoRuntime.queryInterface(XDocumentIndex.class, index);
            }
        }
        return null;
    }

    /** Removes whitespace-only paragraphs stranded immediately before a page-starting paragraph. */
    private void trimEmptyParagraphsBeforePageBreaks(XTextDocument doc, TitlePage titlePage)
            throws Exception {
        List<Paragraph> sequence = Paragraph.topLevelSequence(doc);
        SortedMap<Integer, List<XPropertySet>> pictures = Figures.byParagraph(doc, sequence);
        List<XTextRange> indexes = documentIndexRanges(doc);
        XTextRangeCompare compare =
                UnoRuntime.queryInterface(XTextRangeCompare.class, doc.getText());

        // Work backwards: removing a paragraph break only moves ranges that follow it.
        for (int i = sequence.size() - 1; i >= 0; i--) {
            Paragraph next = sequence.get(i);
            if (next == null || inDocumentIndex(next, indexes, compare)
                    || StructuralHeadings.isBlankText(next.text())
                    || titlePage.contains(next.range()) || !startsNewPage(next)) {
                continue;
            }

            List<String> blanks = new ArrayList<String>();
            for (int j = i - 1; j >= 0; j--) {
                Paragraph previous = sequence.get(j);
                if (previous == null || inDocumentIndex(previous, indexes, compare)
                        || !StructuralHeadings.isBlankText(previous.text())
                        || previous.isInList() || pictures.containsKey(j)
                        || titlePage.contains(previous.range())) {
                    break;
                }
                blanks.add(previous.text());
            }
            if (!blanks.isEmpty()) {
                mergeBlankParagraphsInto(doc, next, blanks);
            }
        }
    }

    /** Anchors of indexes span their section; paragraphs inside them are not document blanks. */
    private List<XTextRange> documentIndexRanges(XTextDocument doc) throws Exception {
        List<XTextRange> result = new ArrayList<XTextRange>();
        XDocumentIndexesSupplier supplier =
                UnoRuntime.queryInterface(XDocumentIndexesSupplier.class, doc);
        if (supplier == null) {
            return result;
        }
        XIndexAccess indexes = supplier.getDocumentIndexes();
        for (int i = 0; i < indexes.getCount(); i++) {
            XTextContent content = UnoRuntime.queryInterface(XTextContent.class, indexes.getByIndex(i));
            if (content == null) {
                continue;
            }
            try {
                XTextRange anchor = content.getAnchor();
                if (anchor != null) {
                    result.add(anchor);
                }
            } catch (Exception detached) {
                // A detached index has no section range to protect from paragraph cleanup.
            }
        }
        return result;
    }

    /** If ranges cannot be compared, conservatively keep the paragraph out of cleanup. */
    private boolean inDocumentIndex(Paragraph paragraph, List<XTextRange> indexes,
            XTextRangeCompare compare) {
        if (indexes.isEmpty()) {
            return false;
        }
        if (compare == null) {
            return true;
        }
        for (XTextRange index : indexes) {
            try {
                if (compare.compareRegionStarts(index, paragraph.range()) >= 0
                        && compare.compareRegionEnds(index, paragraph.range()) <= 0) {
                    return true;
                }
            } catch (Exception incomparable) {
                // Do not edit a paragraph unless it is known to be outside every index section.
                return true;
            }
        }
        return false;
    }

    private boolean startsNewPage(Paragraph paragraph) throws Exception {
        try {
            Object value = paragraph.own().getPropertyValue("BreakType");
            if (value instanceof com.sun.star.uno.Enum) {
                return ((com.sun.star.uno.Enum) value).getValue() == BreakType.PAGE_BEFORE.getValue();
            }
            if (value instanceof Number) {
                return ((Number) value).intValue() == BreakType.PAGE_BEFORE.getValue();
            }
            return BreakType.PAGE_BEFORE.equals(value);
        } catch (Exception unavailable) {
            return false;
        }
    }

    /**
     * Folds each preceding empty paragraph into the next paragraph, then reapplies that
     * paragraph's style and direct layout properties. This keeps a required page break on the
     * heading while removing the blank lines that could otherwise occupy a page of their own.
     */
    private void mergeBlankParagraphsInto(XTextDocument doc, Paragraph heading, List<String> blanks)
            throws Exception {
        String styleName = heading.appliedStyle();
        Map<String, Object> directProperties = directParagraphProperties(heading);
        XText text = heading.range().getText();
        XTextCursor cursor = text.createTextCursorByRange(heading.range().getStart());
        XParagraphCursor paragraphCursor = UnoRuntime.queryInterface(XParagraphCursor.class, cursor);
        if (paragraphCursor == null) {
            return;
        }

        for (String blank : blanks) {
            paragraphCursor.gotoStartOfParagraph(false);
            if (!cursor.goLeft((short) 1, true)) {
                return;
            }
            cursor.setString("");
            paragraphCursor.gotoStartOfParagraph(false);

            if (!blank.isEmpty()) {
                Paragraph.moveRight(cursor, blank.length(), true);
                cursor.setString("");
                paragraphCursor.gotoStartOfParagraph(false);
            }

            XPropertySet merged = UnoRuntime.queryInterface(XPropertySet.class, cursor);
            if (styleName != null && !styleName.isEmpty()) {
                merged.setPropertyValue("ParaStyleName", styleName);
            }
            merged.setPropertyValue("BreakType", BreakType.PAGE_BEFORE);
            for (String property : directProperties.keySet()) {
                merged.setPropertyValue(property, directProperties.get(property));
            }
        }
    }

    /** Paragraph properties set directly on a page-starting paragraph must survive the merge. */
    private Map<String, Object> directParagraphProperties(Paragraph paragraph) throws Exception {
        String[] names = {
                "PageDescName", "PageNumberOffset",
                "ParaAdjust", "ParaLeftMargin", "ParaRightMargin", "ParaFirstLineIndent",
                "ParaTopMargin", "ParaBottomMargin", "ParaLineSpacing", "ParaKeepTogether",
                "ParaSplit", "ParaIsHyphenation", "ParaIsNumberingRestart", "NumberingStartValue",
                "NumberingLevel", "NumberingStyleName", "ParaTabStops"
        };
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        XPropertyState state = UnoRuntime.queryInterface(XPropertyState.class, paragraph.own());
        if (state == null) {
            return result;
        }
        for (String name : names) {
            try {
                if (PropertyState.DIRECT_VALUE.equals(state.getPropertyState(name))) {
                    result.put(name, paragraph.own().getPropertyValue(name));
                }
            } catch (Exception unsupported) {
                // Not every paragraph exposes every optional direct-formatting property.
            }
        }
        return result;
    }

    private void formatHeading(XTextDocument doc, Paragraph heading) throws Exception {
        XPropertySet style = Styles.getOrCreateParagraphStyle(doc, StyleNames.PARA_CONTENTS_HEADING, StyleNames.PARA_DEFAULT);
        StructuralStyle.apply(style, false);
        if (!heading.hasStyle(StyleNames.PARA_CONTENTS_HEADING)) {
            heading.setStyle(StyleNames.PARA_CONTENTS_HEADING);
            heading.resetDirectFormatting(DirectFormatting.HEADING);
            heading.stripTrailingPeriod();
        }
    }

    /** Left-aligned entries in the document's font; deeper levels indented. */
    private void configureEntryStyles(XTextDocument doc) throws Exception {
        for (int level = 1; level <= LEVELS; level++) {
            XPropertySet style = Styles.paragraphStyle(doc, "Contents " + level);
            Typography.applyBaseFont(style);
            style.setPropertyValue("ParaAdjust", ParagraphAdjust.LEFT);
            style.setPropertyValue("ParaFirstLineIndent", 0);
            style.setPropertyValue("ParaLeftMargin", (level - 1) * LEVEL_INDENT);
            style.setPropertyValue("ParaRightMargin", 0);
            // Imported Word documents can attach their numbered-list style to the built-in
            // Contents 1-3 styles. Writer then numbers every generated TOC entry (1, 2, 3...)
            // and indents its text to a list tab stop, pushing long entries and leaders onto
            // separate lines. A contents paragraph is not a list item.
            style.setPropertyValue("NumberingStyleName", "");
        }
    }

    /** A new, empty paragraph after the heading, holding the table of contents. */
    private XDocumentIndex createAfter(XTextDocument doc, Paragraph heading) throws Exception {
        XMultiServiceFactory factory = UnoRuntime.queryInterface(XMultiServiceFactory.class, doc);
        Object index = factory.createInstance("com.sun.star.text.ContentIndex");
        configureIndex(UnoRuntime.queryInterface(XPropertySet.class, index));

        XText text = doc.getText();
        XTextCursor cursor = text.createTextCursorByRange(heading.range().getEnd());
        text.insertControlCharacter(cursor, ControlCharacter.PARAGRAPH_BREAK, false);
        // the new paragraph copies the heading's style; it must not
        UnoRuntime.queryInterface(XPropertySet.class, cursor).setPropertyValue("ParaStyleName", StyleNames.PARA_BODY);
        text.insertTextContent(cursor, UnoRuntime.queryInterface(XTextContent.class, index), false);
        return UnoRuntime.queryInterface(XDocumentIndex.class, index);
    }

    private void configureIndex(XPropertySet index) throws Exception {
        index.setPropertyValue("Title", "");                    // the heading above is the title
        index.setPropertyValue("Level", Short.valueOf((short) LEVELS));
        index.setPropertyValue("CreateFromOutline", Boolean.TRUE);
        index.setPropertyValue("CreateFromMarks", Boolean.FALSE);
        index.setPropertyValue("CreateFromLevelParagraphStyles", Boolean.FALSE);

        XIndexReplace levelFormat = UnoRuntime.queryInterface(XIndexReplace.class, index.getPropertyValue("LevelFormat"));
        for (int level = 1; level <= LEVELS; level++) {
            levelFormat.replaceByIndex(level, entryFormat());
        }
    }

    /**
     * What an entry is made of, in order: number (if the heading has one; LibreOffice adds the space
     * after it), text, a right-aligned tab with a dot leader, page number. The hyperlink tokens make
     * the entry clickable.
     */
    private static PropertyValue[][] entryFormat() {
        return new PropertyValue[][] {
                { value("TokenType", "TokenHyperlinkStart") },
                { value("TokenType", "TokenEntryNumber") },
                { value("TokenType", "TokenEntryText") },
                { value("TokenType", "TokenTabStop"), value("TabStopRightAligned", Boolean.TRUE),
                        value("TabStopFillCharacter", "."), value("WithTab", Boolean.TRUE) },
                { value("TokenType", "TokenPageNumber") },
                { value("TokenType", "TokenHyperlinkEnd") } };
    }

    private static PropertyValue value(String name, Object value) {
        return new PropertyValue(name, 0, value, PropertyState.DIRECT_VALUE);
    }
}
