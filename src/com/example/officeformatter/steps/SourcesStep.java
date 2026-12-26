package com.example.officeformatter.steps;

import com.example.officeformatter.FormattingContext;
import com.example.officeformatter.FormattingStep;
import com.example.officeformatter.util.BodyText;
import com.example.officeformatter.util.NumberingLevels;
import com.example.officeformatter.util.Paragraph;
import com.example.officeformatter.util.StructuralHeadings;
import com.example.officeformatter.util.StyleNames;
import com.example.officeformatter.util.Styles;
import com.example.officeformatter.util.TitlePage;
import com.sun.star.beans.XPropertySet;
import com.sun.star.container.XIndexReplace;
import com.sun.star.text.XTextDocument;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Requirement 7: the list of references.
 *
 * The paragraphs after the structural heading СПИСОК ИСПОЛЬЗОВАННЫХ ИСТОЧНИКОВ, up to the next
 * structural heading, are numbered with Arabic digits and a full stop ("1.", "2." ...) and start
 * at the paragraph indent. They share one list ID and restart at 1, so blank paragraphs do not
 * split the numbering or connect it to the list before the section. Their own list style,
 * "Список источников", keeps ListsStep (which formats "1)" lists) from changing them.
 *
 * Details:
 *  - the heading is found by its text, ignoring case and a final full stop, and must be a
 *    structural heading: already formatted by StructuralHeadingsStep, or bold and unnumbered like one;
 *  - the section ends at the next structural heading or at a Heading 1-3 paragraph;
 *  - empty paragraphs are not numbered, tables inside the section are skipped;
 *  - the entries are moved to "Body Text" like other list items.
 */
public final class SourcesStep implements FormattingStep {

    private static final String HEADING_TEXT = "список использованных источников";
    private static long nextSourceListSequence;

    @Override
    public String titleKey() {
        return "step.sources";
    }

    @Override
    public void apply(FormattingContext ctx) throws Exception {
        XTextDocument doc = ctx.document();
        TitlePage titlePage = ctx.titlePage();
        configureListStyle(doc);

        List<Paragraph> sequence = Paragraph.topLevelSequence(doc);
        for (int i = 0; i < sequence.size(); i++) {
            Paragraph heading = sequence.get(i);
            if (heading == null || !isSourcesHeading(heading, titlePage)) {
                continue;
            }
            List<Paragraph> entries = new ArrayList<Paragraph>();
            for (int j = i + 1; j < sequence.size(); j++) {
                Paragraph entry = sequence.get(j);
                if (entry == null) {
                    continue; // a table
                }
                if (StyleNames.isHeadingLike(entry.styleName())
                        || StructuralHeadings.isStructural(entry, titlePage)) {
                    break;
                }
                if (entry.text().trim().isEmpty()) {
                    continue;
                }
                entries.add(entry);
            }

            String listId = sourceListId(sequence, entries);
            for (int j = 0; j < entries.size(); j++) {
                Paragraph entry = entries.get(j);
                BodyText.apply(entry);
                entry.joinList(StyleNames.LIST_SOURCES, listId, j == 0);
            }
        }
    }

    /**
     * Keeps source entries in their own list instance. An ID is reused only if it belongs to this
     * formatter, every nonblank source entry already has it, and no paragraph outside this section
     * does. Otherwise a fresh ID prevents the first source from continuing an unrelated numbered
     * list; the generated ID is reused on later formatting runs.
     */
    private String sourceListId(List<Paragraph> sequence, List<Paragraph> entries) throws Exception {
        if (entries.isEmpty()) {
            return "";
        }

        String candidate = entries.get(0).listId();
        if (!candidate.startsWith("officeformatter-sources-")) {
            candidate = "";
        }
        if (!candidate.isEmpty()) {
            for (Paragraph entry : entries) {
                if (!candidate.equals(entry.listId())) {
                    candidate = "";
                    break;
                }
            }
        }
        if (!candidate.isEmpty()) {
            Set<Paragraph> sourceEntries = new HashSet<Paragraph>(entries);
            for (Paragraph paragraph : sequence) {
                if (paragraph != null && !sourceEntries.contains(paragraph)
                        && candidate.equals(paragraph.listId())) {
                    candidate = "";
                    break;
                }
            }
        }
        if (!candidate.isEmpty()) {
            return candidate;
        }

        Set<String> used = new HashSet<String>();
        for (Paragraph paragraph : sequence) {
            if (paragraph != null) {
                String id = paragraph.listId();
                if (!id.isEmpty()) {
                    used.add(id);
                }
            }
        }
        String fresh;
        do {
            fresh = "officeformatter-sources-" + nextListId();
        } while (used.contains(fresh));
        return fresh;
    }

    private static synchronized long nextListId() {
        return ++nextSourceListSequence;
    }

    private boolean isSourcesHeading(Paragraph p, TitlePage titlePage) throws Exception {
        String text = p.text().trim().toLowerCase(Locale.ROOT)
                .replaceAll("[.\\s\\u00A0]+$", "")
                .replaceAll("[\\s\\u00A0]+", " ");
        return text.equals(HEADING_TEXT) && StructuralHeadings.isStructural(p, titlePage);
    }

    /** "1." at the paragraph indent, on every level (only the first is used). */
    private void configureListStyle(XTextDocument doc) throws Exception {
        XPropertySet style = Styles.getOrCreateNumberingStyle(doc, StyleNames.LIST_SOURCES);
        XIndexReplace rules = NumberingLevels.rulesOf(style);
        for (int level = 0; level < rules.getCount(); level++) {
            Map<String, Object> values = NumberingLevels.read(rules, level);
            NumberingLevels.setPlainNumber(values, level, ".");
            NumberingLevels.setParagraphIndent(values);
            NumberingLevels.write(rules, level, values);
        }
        NumberingLevels.commit(style, rules);
    }
}
