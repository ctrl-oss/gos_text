package com.example.officeformatter.steps;

import com.example.officeformatter.FormattingContext;
import com.example.officeformatter.FormattingStep;
import com.example.officeformatter.util.DirectFormatting;
import com.example.officeformatter.util.Paragraph;
import com.example.officeformatter.util.StyleNames;
import com.example.officeformatter.util.Styles;
import com.example.officeformatter.util.TitlePage;
import com.example.officeformatter.util.Typography;
import com.sun.star.awt.FontPitch;
import com.sun.star.beans.XMultiPropertySet;
import com.sun.star.beans.XPropertySet;
import com.sun.star.beans.XPropertyState;
import com.sun.star.container.XEnumeration;
import com.sun.star.container.XEnumerationAccess;
import com.sun.star.frame.XController;
import com.sun.star.lang.XServiceInfo;
import com.sun.star.frame.XModel;
import com.sun.star.style.BreakType;
import com.sun.star.style.LineSpacing;
import com.sun.star.style.LineSpacingMode;
import com.sun.star.style.ParagraphAdjust;
import com.sun.star.text.ControlCharacter;
import com.sun.star.text.XPageCursor;
import com.sun.star.text.XParagraphCursor;
import com.sun.star.text.XText;
import com.sun.star.text.XTextContent;
import com.sun.star.text.XTextCopy;
import com.sun.star.text.XTextCursor;
import com.sun.star.text.XTextDocument;
import com.sun.star.text.XTextRange;
import com.sun.star.text.XTextRangeCompare;
import com.sun.star.text.XTextViewCursor;
import com.sun.star.text.XTextTable;
import com.sun.star.text.XTextViewCursorSupplier;
import com.sun.star.uno.UnoRuntime;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Requirement 12: listings (fragments of program code).
 *
 * A listing is a fragment of the text marked with the paragraph style "Листинг" and/or highlighted
 * in black (the colour of the character highlighting):
 *  - the paragraph style "Листинг" is created if the document does not have it, and brought to
 *    the required parameters: a monospace typeface (Courier New), 12 pt, single line spacing,
 *    automatic (black) font colour, no paragraph indent;
 *  - every run of paragraphs highlighted in black (the colour of the character highlighting),
 *    wholly or in part, is a listing: the highlighting goes from it (a character style that
 *    carries the highlighting goes with it), the lines are lifted out of the text into a table of
 *    one cell — the container every listing is written in — and the table takes the place the
 *    lines stood at. A run stops at a paragraph that belongs to something else (a heading, a list
 *    item, a contents entry, a title above a listing) and at a table of the document's own; a
 *    blank line between two highlighted lines is part of the listing, as it is in a table. A line
 *    that is highlighted and already in a table is not lifted anywhere;
 *  - in every paragraph of the style the manual formatting of the paragraph and of the characters
 *    is reset, so that the style alone decides. Paragraphs of the style that follow each other
 *    make one listing: they are not joined into one paragraph, the lines of the code stay
 *    paragraphs, which is what lets the pages be checked line by line;
 *  - every listing gets a line of its own above its first line, "Листинг N — " with an empty name
 *    for the author to fill in. A line written by hand as "Листинг 5. Название" is used as the
 *    title of the listing below it: it is renumbered and rewritten as "Листинг N — Название", the
 *    listings being numbered through the document in the order they appear. A paragraph of
 *    ordinary text is never taken for a title, however short it is: the step cannot tell it from
 *    a sentence of the text;
 *  - every reference to a listing in the text ("листинг 1", "в листинге 2", "листинга 3") is
 *    marked with the character style "Ссылка на листинг" (yellow highlight);
 *  - for every listing that runs over a page break, a paragraph "Продолжение листинга N" is
 *    inserted above the first line of every part that lies on a new page. A line too long for a
 *    whole page is split at the page break, so that the continuation stands above its first line
 *    on the new page. The pages are read once and the lines put in one walk from the top down;
 *  - where a page break falls inside a *short* listing is the one choice the step gives: a listing
 *    that does not fit the room left on the page is cut where the page ends, as the text around it
 *    is (the default), or it goes to the next page whole, leaving that room empty. The whole is
 *    held by the table the listing is written in: a table that may not be split is laid out on one
 *    page, and "Split" of {@code com.sun.star.text.TextTable} is what says so. "ParaSplit" would
 *    not do it, as it keeps a single paragraph from being split and the lines are paragraphs of
 *    their own; keeping every line with the line below it would tie the listing to the text after
 *    it as well. The menu runs the step either way; see {@link ShortListing};
 *  - the paragraphs "Продолжение листинга N" that are already in the document (written by hand
 *    or left by an earlier run) are kept where a part of the listing still begins on a new page,
 *    with the number of that listing, and removed where none does. They are not removed first
 *    and inserted again, because the line split at a page break cannot be joined back.
 *
 * Details:
 *  - not touched: the title page, and text in tables, frames, headers, footers and footnotes;
 *  - a paragraph that belongs to something else is not a title either: a heading, a list item,
 *    an entry of the table of contents, an empty paragraph, a paragraph on the title page. Above
 *    such a paragraph the line "Листинг N — " is inserted, as above a paragraph of text;
 *  - the title gets the style "Название листинга" (the font of the main text, aligned left, no
 *    indent or before/after spacing, kept with the next paragraph), which the continuation paragraphs use as well;
 *  - a title may be written "Листинг 1 — Название", "Листинг 2. Название" or "Листинг № 3
 *    Название": the number is always replaced, a hyphen or short dash becomes an em dash, the
 *    final full stop goes;
 *  - the pages are read from the layout through the view cursor (as the title page is found);
 *    without a window nothing can be said about the pagination, and no continuation is inserted;
 *  - the references are only marked; their numbers are not changed. Marks of an earlier run are
 *    removed first.
 */
public final class ListingsStep implements FormattingStep {

    /**
     * How the listings are treated where a page break falls inside one of them.
     */
    public enum ShortListing {

        /**
         * A listing that has room to begin at the foot of a page but not to stand there whole is
         * carried to the next page, and a "Продолжение листинга N" line stands above it there.
         * Nothing of it is left alone on a page: a listing of four lines at the foot of a page with
         * room for two would otherwise be cut into two parts of two lines, each with a continuation
         * line above it. The cost is the room left at the foot of the page, which stands empty.
         *
         * Only a listing short enough to stand on one page is held: one of more than
         * {@link #LINES_ON_A_PAGE} lines is cut where the pages fall, because holding it could not
         * keep it whole anyway.
         */
        WHOLE,

        /**
         * The listing is cut where the page ends, as the text around it is: the first part stays
         * at the foot of the page, and "Продолжение листинга N" stands above the rest on the page
         * after. No room is wasted, and a short listing is cut into short parts. This is the mode
         * the step runs in unless the other is asked for from the menu.
         */
        SPLIT
    }

    /** How a listing that a page break falls inside is treated. */
    private final ShortListing shortListing;

    /**
     * The step as "Apply all" runs it: a listing is cut where the page ends, as the text around it
     * is. That is what the step did before the choice was added, and it is what the user asked to
     * keep: a listing that begins at the foot of a page begins there and runs on to the next one,
     * rather than being carried over whole and leaving the foot of the page empty. The other way is
     * in the menu for whoever wants it.
     */
    public ListingsStep() {
        this(ShortListing.SPLIT);
    }

    public ListingsStep(ShortListing shortListing) {
        this.shortListing = shortListing;
    }

    private static final String FONT_NAME = "Courier New";
    private static final float FONT_SIZE_PT = 12f;
    /** "Automatic" font colour: Writer shows it black. */
    private static final int AUTOMATIC_COLOR = -1;
    private static final int BLACK = 0x000000;
    private static final int YELLOW = 0xFFFF00;
    /** 0.5 pt rounded to UNO's 1/100 mm border-width unit (18 = 0.18 mm). */
    private static final short LISTING_BORDER_WIDTH_HMM = (short) 18;
    private static final String EM_DASH = "\u2014";

    /** "Листинг" at the start, not part of a longer word ("Листинги"). */
    private static final Pattern TITLE_START = Pattern.compile(
            "^\\s*листинг(?![\\p{L}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /**
     * After the word: an optional number such as 3, 1.2 or А.2. The number is optional so that
     * the pattern always matches, as in FiguresStep.
     */
    private static final Pattern TITLE_NUMBER = Pattern.compile(
            "^[\\s\\u00A0]*(?:№[\\s\\u00A0]*)?(?:\\p{Lu}\\.\\d+(?:\\.\\d+)*|\\d+(?:\\.\\d+)*)?");
    /** After the number: an optional full stop or colon, then an optional hyphen or dash. */
    private static final Pattern TITLE_SEPARATOR = Pattern.compile(
            "^[\\s\\u00A0]*[.:]?[\\s\\u00A0]*(?:[-\\u2010-\\u2015\\u2212][\\s\\u00A0]*)?");
    /**
     * The lines of the style "Листинг" a page holds in the standards this step serves: A4, the
     * margins of the first step, twelve-point single-spaced lines of Courier New, worked out from
     * the page the user's document is set to (21 x 29.7 cm, 2 cm margins on every side: some 25.7
     * cm of text at 4.87 mm a line). A listing with more lines than this does not fit a page, so
     * holding it would not keep it whole: it is left to the page breaks.
     */
    private static final int LINES_ON_A_PAGE = 52;

    /**
     * The most rounds the walk over the pages may take, one cut a round: a guard against a
     * document that never settles, not a limit on how long a listing may be.
     */
    private static final int MAX_ROUNDS = 200;

    /** The whole paragraph is "Продолжение листинга N" (the number may be missing). */
    private static final Pattern CONTINUATION = Pattern.compile(
            "^\\s*продолжение[\\s\\u00A0]+листинга(?:[\\s\\u00A0]+(?:№[\\s\\u00A0]*)?\\d+\\.?)?\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** The number a "Продолжение листинга N" line carries, where it carries one. */
    private static final Pattern CONTINUATION_NUMBER = Pattern.compile(
            "продолжение[\\s\\u00A0]+листинга[\\s\\u00A0]+(?:№[\\s\\u00A0]*)?(\\d+)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** "листинг 3", "листинге 2", "листинга 1": the word in any case form, and a listing number. */
    private static final Pattern REFERENCE = Pattern.compile(
            "(?<![\\p{L}\\p{N}])(?:листинг|листинга|листингу|листингом|листинге|листинги|листингов"
                    + "|листингам|листингами|листингах)[\\s\\u00A0]*(?:№[\\s\\u00A0]*)?\\d+",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** The number of the listing whose last continuation part is the next scan checkpoint. */
    private static final class PaginationScan {
        final int listingNumber;
        /** A stable point in the new part: pages before it need not be reread next round. */
        final XTextRange refreshFrom;

        PaginationScan(int listingNumber, XTextRange refreshFrom) {
            this.listingNumber = listingNumber;
            this.refreshFrom = refreshFrom;
        }
    }

    /**
     * The page starts of the current forward scan, read lazily from Writer's layout.
     *
     * Moving the view cursor to ask for every paragraph's page makes Writer place the position,
     * which can lay the document out again after a change. Instead, this cursor walks page starts
     * only as the scan reaches them, and the page of each paragraph is found by comparing ranges.
     * A split ends the round, so page starts beyond that first split need not be read yet.
     */
    private static final class Pages {
        private final XTextViewCursor view;
        private final XPageCursor pages;
        private final XTextRange saved;
        /** Page starts read so far, from the first page of this forward snapshot onward. */
        private final List<XTextRange> starts = new ArrayList<XTextRange>();
        private XTextDocument doc;
        private XTextRangeCompare compare;
        /** Page index for the forward-only listing scan, zero-based. */
        private int lastPageIndex;
        /** The document page number of starts[0], for the rare direct-cursor fallback. */
        private int firstPageNumber = 1;
        /** What comparing two positions returns when the first of them is the earlier one. */
        private int before = 0;
        /** False when the first cached page boundary is inside a cell, outside the body text. */
        private boolean pageStartsComparable;
        /** No later page start exists in this layout. */
        private boolean noMorePages;
        /** A fallback query moved the view cursor away from the last cached page start. */
        private boolean resetBeforePageAdvance;

        private Pages(XTextViewCursor view, XPageCursor pages, XTextRange saved) {
            this.view = view;
            this.pages = pages;
            this.saved = saved;
        }

        /** Null if the document is not shown: there is no layout to read the pages from. */
        static Pages of(XTextDocument doc) throws Exception {
            XModel model = UnoRuntime.queryInterface(XModel.class, doc);
            XController controller = model == null ? null : model.getCurrentController();
            XTextViewCursorSupplier supplier = controller == null ? null
                    : UnoRuntime.queryInterface(XTextViewCursorSupplier.class, controller);
            if (supplier == null) {
                return null;
            }
            XTextViewCursor view = supplier.getViewCursor();
            XPageCursor pages = UnoRuntime.queryInterface(XPageCursor.class, view);
            if (pages == null) {
                return null;
            }
            Pages layout = new Pages(view, pages, view.getStart());
            layout.doc = doc;
            try {
                layout.refresh(null);
                return layout;
            } catch (Exception noLayout) {
                try {
                    layout.restore();
                } catch (Exception cannotRestore) {
                    // Keep the page-layout failure that made the scan unavailable.
                }
                throw noLayout;
            }
        }

        /**
         * Starts at the next scan point and records later page starts only as the scan reaches
         * them. Page starts before a cut, or beyond this round's first split, need not be read.
         */
        void refresh(XTextRange from) throws Exception {

            fresh = true;
            changedAt = null;
            lastPageIndex = 0;
            starts.clear();
            noMorePages = false;
            resetBeforePageAdvance = false;
            before = 0;
            pageStartsComparable = false;
            compare = null;
            boolean positioned = false;
            if (from != null) {
                try {
                    // The continuation paragraph is a top-level text range, even though the
                    // split listing itself is in a cell. Start at the page it now begins.
                    view.gotoRange(from, false);
                    positioned = pages.jumpToStartOfPage();
                } catch (Exception staleCheckpoint) {
                    // A producer may invalidate a live range when inserting a table. The full
                    // walk below is the safe fallback and preserves the old behavior.
                }
            }
            if (!positioned) {
                view.gotoRange(doc.getText().getStart(), false);
                pages.jumpToFirstPage();
                positioned = pages.jumpToStartOfPage();
            }
            if (positioned) {
                starts.add(view.getStart());
                firstPageNumber = pages.getPage();
                compare = UnoRuntime.queryInterface(XTextRangeCompare.class, doc.getText());
            } else {
                noMorePages = true;
                firstPageNumber = 1;
            }

        }

        /** Reads only the next page boundary, and only when a scan reaches it. */
        private boolean readNextPageStart() throws Exception {
            if (noMorePages || starts.isEmpty()) {
                return false;
            }

            if (resetBeforePageAdvance) {
                // pageOf() may have moved the view cursor for its uncommon cross-text fallback.
                view.gotoRange(starts.get(starts.size() - 1), false);
                resetBeforePageAdvance = false;
            }
            if (!pages.jumpToNextPage() || !pages.jumpToStartOfPage()) {
                noMorePages = true;
                return false;
            }
            XTextRange start = view.getStart();
            if (UnoRuntime.areSame(starts.get(starts.size() - 1), start)) {
                noMorePages = true; // the cursor did not move: the last page is behind us
                return false;
            }
            starts.add(start);
            if (starts.size() == 2 && compare != null) {
                // The document start precedes every later page start; this tells the sign of a
                // comparison apart even when the snapshot begins part-way through the document.
                // Writer's body comparator cannot compare a page that starts inside a table
                // cell. In that case page-start ordering is unavailable and pageOf must use the
                // view cursor directly instead of treating the zero sign as page one.
                try {
                    before = compare.compareRegionStarts(doc.getText().getStart(), start);
                    pageStartsComparable = before != 0;
                } catch (com.sun.star.lang.IllegalArgumentException cellPageStart) {
                    before = 0;
                    pageStartsComparable = false;
                }
            }
            return true;

        }

        /**
         * The page index within the current forward snapshot, from 1: the last page start at or
         * above the position. Only page equality and order are needed by the split scan; a position
         * that cannot be compared with the starts is asked of the cursor as a fallback.
         */
        /** True while the reading is of the document as it stands. */
        private boolean fresh = true;
        /** A forward checkpoint after the last edit; earlier page starts cannot affect this scan. */
        private XTextRange changedAt;

        /** The document has changed; only pages from the next scan checkpoint are needed. */
        void changed(XTextRange from) {
            fresh = false;
            changedAt = from;
        }

        int pageOf(XTextRange position) throws Exception {

            if (!fresh) {
                refresh(changedAt); // only later pages can affect the resumed scan
            }
            if (compare == null || starts.isEmpty()) {
                return 1;
            }
            try {
                XTextRange start = position.getStart();
                // Read page starts on demand. A split usually ends this round after one page
                // boundary, so walking every later page in the document would be wasted work.
                while (true) {
                    if (lastPageIndex + 1 >= starts.size() && !readNextPageStart()) {
                        return lastPageIndex + 1;
                    }
                    if (!pageStartsComparable || before == 0) {
                        return pageOfWithViewCursor(position);
                    }
                    short comparison;

                    comparison = compare.compareRegionStarts(start,
                            starts.get(lastPageIndex + 1));

                    if (comparison == before) {
                        return lastPageIndex + 1; // before the next page's start
                    }
                    lastPageIndex++;
                }
            } catch (com.sun.star.lang.IllegalArgumentException otherText) {
                return pageOfWithViewCursor(position);
            }

        }

        /**
         * Reads a cell position's page from the Writer view cursor. A range comparator queried on
         * the document text can compare only ranges in that text; when either range is in a cell,
         * Writer throws IllegalArgumentException. The non-expanding view-cursor move is the
         * supported cross-text fallback.
         */
        private int pageOfWithViewCursor(XTextRange position) throws Exception {
            view.gotoRange(position, false);
            resetBeforePageAdvance = true;
            int page = pages.getPage();
            int targetPageIndex = Math.max(0, page - firstPageNumber);
            while (targetPageIndex >= starts.size() && readNextPageStart()) {
                // Extend the lazy page-start cache through the directly-read page.
            }
            lastPageIndex = starts.isEmpty() ? 0
                    : Math.min(targetPageIndex, starts.size() - 1);
            return lastPageIndex + 1;
        }

        /** A page start and range comparator are both needed to map code lines to pages. */
        boolean hasUsableLayout() {
            return compare != null && !starts.isEmpty();
        }

        /** Puts the user's cursor back where it was. */
        void restore() throws Exception {
            view.gotoRange(saved, false);
        }
    }

    @Override
    public String titleKey() {
        return shortListing == ShortListing.WHOLE ? "step.listingsWhole" : "step.listings";
    }

    @Override
    public void apply(FormattingContext ctx) throws Exception {
        XTextDocument doc = ctx.document();
        TitlePage titlePage = ctx.titlePage();

        XPropertySet listingStyle = Styles.getOrCreateParagraphStyle(doc, StyleNames.PARA_LISTING,
                StyleNames.PARA_DEFAULT);
        configureListingStyle(listingStyle);

        XPropertySet titleStyle = Styles.getOrCreateParagraphStyle(doc, StyleNames.PARA_LISTING_TITLE,
                StyleNames.PARA_DEFAULT);
        configureTitleStyle(titleStyle);

        XPropertySet referenceStyle = Styles.getOrCreateCharacterStyle(doc,
                StyleNames.CHAR_LISTING_REFERENCE);
        configureReferenceStyle(referenceStyle);

        // The code the author highlighted in black is a listing in the making: it is lifted out of
        // the text into the cell of a table, which is what a listing is written in. Nothing below
        // would see it otherwise — every pass reads the tables, and text that is not in a table is
        // the text around a listing. It goes first, so that the listing is styled and numbered by
        // the same passes as the ones the author wrote as tables.
        wrapHighlighted(doc, titlePage);

        // The listings are the single-cell tables, and the paragraphs of the text are what stands
        // between them. Everything below works on the two together: a listing is a table, and the
        // title of a listing is a paragraph above it.
        ListingParts.Elements elements = ListingParts.elements(doc);
        List<Listing> listings = collectListings(elements, titlePage);

        // Do not destroy the only known page boundaries when Writer cannot expose a usable layout.
        // In that case the old one-table-per-page parts and their continuation lines are the safe
        // fallback: style each part as it stands and leave the page breaks for Writer. If layout is
        // available, join the parts and let the paginator write fresh boundaries below.
        boolean layoutAvailable = hasPageLayout(doc);
        if (!layoutAvailable && shortListing == ShortListing.SPLIT) {
            // Without page information, keep the title with what Writer treats as the next object:
            // the single-row table. The visible-layout path below can instead let the title stay
            // with the first code that fits, then keep it with the code only when no line fits.
            titleStyle.setPropertyValue("ParaKeepTogether", Boolean.TRUE);
        }
        if (layoutAvailable) {
            for (Listing listing : listings) {
                ListingParts.join(doc, listing);
            }
            // Old page parts can be discarded only when the paginator has a usable Writer layout
            // with which to replace their continuation markers.
            removeStaleContinuations(doc, titlePage);
            elements = ListingParts.elements(doc);
            listings = collectListings(elements, titlePage);
        }

        // The code of a cell may be one paragraph with the lines broken inside it — a paste into a
        // cell arrives that way, and so does a document written before there were listings. The
        // step reads a line of the code as a paragraph of the cell: it is what lets the pages be
        // read line by line and a listing be cut where a page ends, and what makes the style of the
        // code reach every line of it.
        int spread = spreadCellLines(doc);
        if (spread > 0) {
            elements = ListingParts.elements(doc);
            listings = collectListings(elements, titlePage);
        }

        // From the end of the document to the start: inserting a title shifts what comes after
        // it, and the indices of the paragraphs before it stay valid.
        for (int i = listings.size() - 1; i >= 0; i--) {
            Listing listing = listings.get(i);
            styleListing(doc, listing);
            if (listing.title != null) {
                rewriteTitle(listing.title, i + 1);
            } else {
                XTextCursor place = anchoredPlace(doc, listing.firstPart());
                if (place != null) {
                    insertAbove(doc, place, prefix(i + 1));
                } else {
                    // The producer will not make a cursor at the anchor of a table: the line is
                    // written at the end of the paragraph above the table, with the break in front
                    // of it, which leaves it a paragraph of its own between that text and the
                    // table. The break the write left behind the line — the one that parts it from
                    // the paragraph it was written into — is the empty paragraph that then stands
                    // between the line and its table, and it is taken away: a title that is not
                    // the paragraph just above its listing is no title of it on the next run, and
                    // the step would put a second title above the first.
                    XTextCursor below = placeBeforeTable(doc, listing.firstPart());
                    if (below != null) {
                        insertAbove(doc, below, prefix(i + 1), true);
                        removeEmptyAbove(doc, listing.firstPart());
                    }
                }
            }
        }
        // The mode is one for the listing: its parts are pages of one listing, and a part that an
        // earlier run cut is laid out the way the listing is laid out now. The mode is decided here
        // rather than while the listings are styled, because the listing is a whole only after its
        // parts are joined: a listing of four cells left by an earlier run is one listing of one
        // cell by now, and it is that cell the hold is put on. A table that may not be split is
        // laid out whole or not at all, so the hold goes on every part the listing has.
        for (Listing listing : listings) {
            if (held(listing)) {
                for (XTextTable part : listing.parts) {
                    setQuietly(ListingParts.properties(part), "Split", Boolean.FALSE);
                }
            }
        }
        markReferences(doc);
        // The tables are as the mode made them, and the pages are read with them as they lie: a
        // listing held whole has no part on a page after the one it begins on, so nothing is put
        // above it, and a listing that was cut is continued as it is in the other mode.
        //
        // Everything else is a listing the walk below may cut, and every part of it is cut where
        // its own page ends: the rest of a listing of four pages would otherwise run on inside the
        // cell of the third one. The parts an earlier run left are already tables that may be
        // split; the first part may be one the mode set, and it is set again here.
        for (Listing listing : listings) {
            if (held(listing)) {
                continue;   // a listing held whole is a table that may not be split, every part of it
            }
            for (XTextTable part : listing.parts) {
                if (Boolean.FALSE.equals(ListingParts.properties(part).getPropertyValue("Split"))) {
                    setQuietly(ListingParts.properties(part), "Split", Boolean.TRUE);
                }
            }
        }
        if (layoutAvailable) {
            paginate(doc, titlePage);
        }
    }

    // ---- the styles ----

    private void configureListingStyle(XPropertySet style) throws Exception {
        for (String suffix : new String[] { "", "Asian", "Complex" }) {
            style.setPropertyValue("CharFontName" + suffix, FONT_NAME);
            // so that a substituted font is monospace as well
            style.setPropertyValue("CharFontPitch" + suffix, FontPitch.FIXED);
            style.setPropertyValue("CharHeight" + suffix, FONT_SIZE_PT);
        }
        style.setPropertyValue("CharColor", Integer.valueOf(AUTOMATIC_COLOR));

        style.setPropertyValue("ParaLineSpacing", singleSpacing());
        style.setPropertyValue("ParaAdjust", ParagraphAdjust.LEFT);
        style.setPropertyValue("ParaFirstLineIndent", 0);
        style.setPropertyValue("ParaLeftMargin", 0);
        style.setPropertyValue("ParaRightMargin", 0);
        style.setPropertyValue("ParaTopMargin", 0);
        style.setPropertyValue("ParaBottomMargin", 0);
        style.setPropertyValue("ParaIsHyphenation", Boolean.FALSE);
        // "ParaKeepTogether" is "keep with the next paragraph" in the UNO API, and it is not what
        // a listing is held by: it would tie every listing to the paragraph below it.
        style.setPropertyValue("ParaKeepTogether", Boolean.FALSE);
        // "ParaSplit" is "this paragraph may be split over the pages" in the UNO API: TRUE lets a
        // page break fall inside it. It must be TRUE, and setting it to FALSE was a fault of its
        // own — in ODF it is keep-together="always", which is a paragraph that Writer refuses to
        // break, so a listing written as *one* paragraph (a line of 554 characters is one, whatever
        // it wraps to) was carried to the next page as a whole rather than cut where the page ends,
        // and the foot of the page stood empty. A listing of several paragraphs was not affected;
        // that is why the fault only ever showed on the one-line listings of the user's document.
        //
        style.setPropertyValue("ParaSplit", Boolean.TRUE);
        style.setPropertyValue("BreakType", BreakType.NONE);
        style.setPropertyValue("FollowStyle", StyleNames.PARA_BODY);
    }

    /** The title and continuation lines: main-text typography; the page mode decides the keep. */
    private void configureTitleStyle(XPropertySet style) throws Exception {
        Typography.applyBaseFont(style);

        style.setPropertyValue("ParaLineSpacing", singleSpacing());
        style.setPropertyValue("ParaAdjust", ParagraphAdjust.LEFT);
        style.setPropertyValue("ParaFirstLineIndent", 0);
        style.setPropertyValue("ParaLeftMargin", 0);
        style.setPropertyValue("ParaRightMargin", 0);
        style.setPropertyValue("ParaTopMargin", 0);
        style.setPropertyValue("ParaBottomMargin", 0);
        style.setPropertyValue("ParaIsHyphenation", Boolean.FALSE);
        // In Writer, keeping a paragraph with a following table can move the whole one-row listing
        // with its title, even when the split mode should use the rows that fit at the page foot.
        // Split mode leaves the title unglued; the page scan keeps it with the first code line only
        // when no code line can fit beside it. Whole mode retains the old keep-with-table behavior.
        style.setPropertyValue("ParaKeepTogether",
                Boolean.valueOf(shortListing == ShortListing.WHOLE));
        style.setPropertyValue("BreakType", BreakType.NONE);
        style.setPropertyValue("FollowStyle", StyleNames.PARA_BODY);
    }

    private void configureReferenceStyle(XPropertySet style) throws Exception {
        style.setPropertyValue("CharBackColor", Integer.valueOf(YELLOW));
        style.setPropertyValue("CharBackTransparent", Boolean.FALSE);
    }

    private static LineSpacing singleSpacing() {
        LineSpacing single = new LineSpacing();
        single.Mode = LineSpacingMode.PROP;
        single.Height = 100;
        return single;
    }

    // ---- the code the author highlighted in black ----

    /**
     * Lifts every run of black-highlighted paragraphs out of the text into a table of one cell,
     * and says how many tables it wrote.
     *
     * The highlighting of a listing is the way the author marked the code before there were
     * tables: Word writes it, and so does a paste from an editor that shows the code on black. It
     * is read here, paragraph by paragraph, from the top of the document down; a run of
     * highlighted paragraphs is one listing, and the table takes the place the first line of it
     * stood at.
     *
     * A blank line between two highlighted lines does not end the run: the author separates the
     * parts of a program with empty lines, and a listing written as a table keeps such a line
     * inside its cell. A paragraph that belongs to something else does end it, and so does a
     * paragraph that is a title of a listing — a title may be highlighted together with the code
     * under it, and lifting it into the cell would number it as a line of the code.
     *
     * The paragraphs are written as tables from the last to the first: a table is put into the
     * text where the run stood, and the paragraphs of the runs above it keep their places.
     */
    private static int wrapHighlighted(XTextDocument doc, TitlePage titlePage) throws Exception {
        List<List<Paragraph>> runs = highlightedRuns(doc, titlePage);
        int written = 0;
        for (int i = runs.size() - 1; i >= 0; i--) {
            if (writeListingTable(doc, runs.get(i))) {
                written++;
            }
        }
        return written;
    }

    /**
     * The runs of black-highlighted paragraphs of the document's own text, in the order they stand
     * in it. Every run is a listing: the lines of one cell, in order.
     */
    private static List<List<Paragraph>> highlightedRuns(XTextDocument doc, TitlePage titlePage)
            throws Exception {
        List<List<Paragraph>> runs = new ArrayList<List<Paragraph>>();
        List<Paragraph> current = null;
        for (Object element : topLevelElements(doc)) {
            XServiceInfo info = UnoRuntime.queryInterface(XServiceInfo.class, element);
            if (info == null || !info.supportsService("com.sun.star.text.Paragraph")) {
                current = flush(runs, current);     // a table: the run ends at it
                continue;
            }
            Paragraph p = Paragraph.inCell(element, doc);
            if (p != null && !titlePage.contains(p.range()) && isHighlighted(p)
                    && !isTitle(p, titlePage)) {
                if (current == null) {
                    current = new ArrayList<Paragraph>();
                }
                current.add(p);
                continue;
            }
            // A blank line between two highlighted lines is a line of the code, as an empty line
            // inside the cell of a listing is. It only belongs to the listing where a highlighted
            // line follows it on the other side; a blank line at the end of a run is the spacing
            // of the text, and a listing does not open with one either.
            if (current != null && isBlank(p) && highlightedBelow(doc, p, titlePage)) {
                current.add(p);
                continue;
            }
            current = flush(runs, current);
        }
        flush(runs, current);
        return runs;
    }

    /**
     * True if a highlighted line of the code stands below the paragraph given, with nothing but
     * blank lines between the two: what makes a blank line a line of the code rather than the
     * spacing of the text around it.
     */
    private static boolean highlightedBelow(XTextDocument doc, Paragraph p, TitlePage titlePage)
            throws Exception {
        List<Object> elements = topLevelElements(doc);
        int at = -1;
        for (int i = 0; i < elements.size(); i++) {
            Paragraph found = Paragraph.inCellOrNull(elements.get(i), doc);
            if (found != null && UnoRuntime.areSame(found.range(), p.range())) {
                at = i;
                break;
            }
        }
        for (int i = at + 1; i >= 0 && i < elements.size(); i++) {
            Paragraph found = Paragraph.inCellOrNull(elements.get(i), doc);
            if (found == null) {
                return false;   // a table: the run ends there
            }
            if (titlePage.contains(found.range())) {
                return false;
            }
            if (isBlank(found)) {
                continue;
            }
            return isHighlighted(found) && !isTitle(found, titlePage);
        }
        return false;
    }

    private static List<Paragraph> flush(List<List<Paragraph>> runs, List<Paragraph> current) {
        if (current != null) {
            runs.add(current);
        }
        return null;
    }

    /**
     * True if any character of the paragraph is highlighted in black: a black background, which is
     * not transparent. The highlighting is in the characters, so the portions of the paragraph are
     * what is asked — a highlight set over part of a line is the usual way the code is marked.
     */
    private static boolean isHighlighted(Paragraph p) throws Exception {
        if (p.range().getText() == null) {
            return false;   // a range that stands for a table holds no characters to ask
        }
        XEnumerationAccess access = UnoRuntime.queryInterface(XEnumerationAccess.class, p.range());
        if (access == null) {
            return false;
        }
        XEnumeration portions = access.createEnumeration();
        while (portions.hasMoreElements()) {
            Object element = portions.nextElement();
            XPropertySet portion = UnoRuntime.queryInterface(XPropertySet.class, element);
            if (portion != null && isBlack(portion)) {
                return true;
            }
        }
        return isBlack(p.own());
    }

    private static boolean isBlack(XPropertySet props) throws Exception {
        try {
            Object transparent = props.getPropertyValue("CharBackTransparent");
            if (Boolean.TRUE.equals(transparent)) {
                return false;
            }
            Object colour = props.getPropertyValue("CharBackColor");
            return colour instanceof Number && ((Number) colour).intValue() == BLACK;
        } catch (com.sun.star.beans.UnknownPropertyException notAProperty) {
            return false;
        }
    }

    /**
     * Takes the black highlighting off a part of a paragraph. The character style goes first: where
     * the highlighting comes from a character style, clearing the direct formatting alone would
     * leave it in place.
     */
    private static void clearHighlight(Object portion) throws Exception {
        XTextRange range = UnoRuntime.queryInterface(XTextRange.class, portion);
        if (range == null) {
            return;
        }
        XTextCursor cursor = range.getText().createTextCursorByRange(range);
        XPropertyState state = UnoRuntime.queryInterface(XPropertyState.class, cursor);
        if (state == null) {
            return;
        }
        state.setPropertyToDefault("CharStyleName");
        state.setPropertyToDefault("CharBackColor");
        state.setPropertyToDefault("CharBackTransparent");
    }

    /**
     * Writes the lines of a run into a table of one cell that stands where the first of them stood,
     * and takes the lines out of the text. False if no table could be written — the lines are then
     * left where they are, with the style the listing gives them and no table about them.
     */
    private static boolean writeListingTable(XTextDocument doc, List<Paragraph> run) throws Exception {
        if (run.isEmpty()) {
            return false;
        }
        // The text of the lines is read first: the highlighting goes before any of them moves, and
        // a line that has moved is no longer at the place it was read from.
        List<String> lines = new ArrayList<String>();
        for (Paragraph p : run) {
            lines.addAll(linesOfText(p.text()));
        }
        for (Paragraph p : run) {
            removeHighlight(p);
        }
        XTextCursor place = doc.getText().createTextCursorByRange(run.get(0).range().getStart());
        place.collapseToStart();
        XTextTable table = putTableAt(doc, place);
        if (table == null) {
            return false;
        }
        Listing.append(Listing.textOf(table), lines);
        // The lines are taken out of the text now that they stand in the cell. The cursor that
        // covers them is made after the table was written: writing it moved the lines one place
        // down, and a cursor made before it would cover the wrong paragraphs.
        XTextCursor gone = doc.getText().createTextCursorByRange(run.get(0).range().getStart());
        gone.gotoRange(run.get(run.size() - 1).range().getEnd(), true);
        gone.setString("");
        removeEmptyBelowTable(doc, table);
        formTable(table, true);     // the lines are about to be styled, which sets the mode
        List<Paragraph> made =
                com.example.officeformatter.util.ListingTables.paragraphsOf(doc, table);
        for (Paragraph p : made) {
            p.setStyleKeepingEmphasis(StyleNames.PARA_LISTING);
            p.resetDirectFormatting(DirectFormatting.LISTING);
        }
        return true;
    }

    /**
     * Takes away the empty paragraph the text is left with between a table and the paragraph below
     * it once the lines were lifted out of it. Only a paragraph that holds nothing goes: the text
     * that follows the table is a paragraph of its own, and it stays.
     */
    private static void removeEmptyBelowTable(XTextDocument doc, XTextTable table) throws Exception {
        List<Object> elements = topLevelElements(doc);
        boolean seen = false;
        for (Object element : elements) {
            if (!seen) {
                XTextTable found = UnoRuntime.queryInterface(XTextTable.class, element);
                if (found != null && UnoRuntime.areSame(found, table)) {
                    seen = true;
                }
                continue;
            }
            XServiceInfo info = UnoRuntime.queryInterface(XServiceInfo.class, element);
            if (info == null || !info.supportsService("com.sun.star.text.Paragraph")) {
                return;         // another table stands right below: there is nothing to take away
            }
            Paragraph p = Paragraph.inCell(element, doc);
            if (!isBlank(p)) {
                return;         // the text that follows the listing: it keeps its paragraph
            }
            XTextCursor cursor = p.range().getText().createTextCursorByRange(p.range().getStart());
            cursor.goLeft((short) 1, true);     // the break before the empty paragraph
            cursor.setString("");
            return;
        }
    }

    /**
     * The start of the paragraph below the one a cursor stands in: the place a table written under a
     * line goes, which is the paragraph the line's break left below it.
     */
    private static XTextCursor underLine(XTextCursor inParagraph) throws Exception {
        XTextCursor at = inParagraph.getText().createTextCursorByRange(inParagraph);
        com.sun.star.text.XParagraphCursor paragraph = UnoRuntime.queryInterface(
                com.sun.star.text.XParagraphCursor.class, at);
        paragraph.gotoEndOfParagraph(false);
        at.goRight((short) 1, false);   // over the break: the start of the paragraph below
        return at;
    }

    /**
     * A table of one cell, put into the text at a position. The table is written there with the
     * paragraph it hangs at, and that paragraph goes one place above it in the text: a table is
     * always a paragraph of its own in the text, never the first thing in it.
     */
    private static XTextTable putTableAt(XTextDocument doc, XTextCursor at) throws Exception {
        com.sun.star.lang.XMultiServiceFactory factory =
                UnoRuntime.queryInterface(com.sun.star.lang.XMultiServiceFactory.class, doc);
        if (factory == null) {
            return null;
        }
        Object made = factory.createInstance("com.sun.star.text.TextTable");
        XTextTable table = UnoRuntime.queryInterface(XTextTable.class, made);
        if (table == null) {
            return null;
        }
        table.initialize(1, 1);
        XTextContent content = UnoRuntime.queryInterface(XTextContent.class, table);
        at.getText().insertTextContent(at, content, false);
        return table;
    }

    /** Takes the black highlighting off every character of a paragraph. */
    private static void removeHighlight(Paragraph p) throws Exception {
        XEnumerationAccess access = UnoRuntime.queryInterface(XEnumerationAccess.class, p.range());
        if (access != null) {
            List<Object> portions = new ArrayList<Object>();
            XEnumeration enumeration = access.createEnumeration();
            while (enumeration.hasMoreElements()) {
                portions.add(enumeration.nextElement());
            }
            for (Object portion : portions) {
                clearHighlight(portion);
            }
        }
        clearHighlight(p.range());
    }

    /** The top-level elements of the document's text, in the order they stand in it. */
    private static List<Object> topLevelElements(XTextDocument doc) throws Exception {
        List<Object> elements = new ArrayList<Object>();
        XEnumerationAccess access = UnoRuntime.queryInterface(XEnumerationAccess.class, doc.getText());
        if (access == null) {
            return elements;
        }
        XEnumeration enumeration = access.createEnumeration();
        while (enumeration.hasMoreElements()) {
            elements.add(enumeration.nextElement());
        }
        return elements;
    }

    // ---- the listings, which are tables ----

    /**
     * Gives the listing the form a listing has in this document: the code in the one cell of the
     * table, set in the style of the code, and a thin black border around the cell without space
     * between the border and the text.
     *
     * The cell is what makes a listing a listing, so the lines inside it are set, not moved: an
     * author may have written anything into the cell, and it is all code as far as the document is
     * concerned. What the step does not do is join them into one paragraph: the lines stay
     * paragraphs, which is what lets the pages be read line by line.
     */
    private void styleListing(XTextDocument doc, Listing listing) throws Exception {
        boolean split = Boolean.valueOf(splittable(listing)).booleanValue();
        for (XTextTable table : listing.parts) {
            // A listing opens with its first line of code: an empty line above it is the room the
            // code was written in, not a line of it (see ListingTables#trimStart). This also lets
            // the no-layout fallback style every old page-part without first joining it.
            com.example.officeformatter.util.ListingTables.trimStart(table);
            formTable(table, split);
            for (Paragraph p : com.example.officeformatter.util.ListingTables.paragraphsOf(doc, table)) {
                if (p.isInList()) {
                    // A bullet or a number in front of a line of code is not part of the style.
                    p.setProperty("NumberingStyleName", "");
                }
                // The style is written only where the line is not of it already: Writer gives a
                // paragraph it has been written to an automatic style of its own — "P14" and the
                // like, made from the style it is really of — and the name the paragraph reports is
                // that one, never the name of the style the author applied. Writing the name back on
                // every run is a write that leaves the paragraph as it was, and the protocol of the
                // run counts every line of every listing as changed on a document the run made.
                if (!StyleNames.PARA_LISTING.equals(p.appliedStyle())) {
                    p.setStyleKeepingEmphasis(StyleNames.PARA_LISTING);
                }
                p.resetDirectFormatting(DirectFormatting.LISTING);
            }
        }
    }

    /**
     * A listing table has a solid black 0.5 pt border and no space between the cell and the text
     * of the page. The thin outline identifies the code block without giving it a padded frame.
     *
     * Whether the table may be cut by a page break is the one thing here that the caller decides:
     * {@code split} is false in the mode that keeps a listing whole. A table of Writer is split
     * over the pages by default, and a row of it is cut by the break where the cell is taller than
     * the page; {@code Split} of the table is what lets the whole of it go to the next page instead
     * (see {@code com.sun.star.text.TextTable} in the API: "Setting this property to FALSE prevents
     * the table from getting spread on two pages").
     */
    private static void formTable(XTextTable table, boolean split) throws Exception {
        XPropertySet props = ListingParts.properties(table);
        if (props == null) {
            return;
        }
        com.sun.star.table.BorderLine thinBlack = new com.sun.star.table.BorderLine();
        thinBlack.Color = BLACK;
        thinBlack.InnerLineWidth = 0;
        thinBlack.OuterLineWidth = LISTING_BORDER_WIDTH_HMM;
        thinBlack.LineDistance = 0;
        com.sun.star.table.TableBorder border = new com.sun.star.table.TableBorder();
        border.TopLine = thinBlack;
        border.BottomLine = thinBlack;
        border.LeftLine = thinBlack;
        border.RightLine = thinBlack;
        border.IsTopLineValid = true;
        border.IsBottomLineValid = true;
        border.IsLeftLineValid = true;
        border.IsRightLineValid = true;
        // Set the table-format property group in one bridge call where the producer exposes the
        // multi-property interface. Unknown legacy border aliases are ignored by that interface;
        // if a producer rejects the batch, keep the original quiet per-property behavior.
        // XMultiPropertySet requires names in alphabetical order; keep the values aligned.
        String[] names = {
            "BottomBorder", "BottomMargin", "HoriOrient", "IsWidthRelative", "LeftBorder",
            "LeftMargin", "RelativeWidth", "RepeatHeadline", "RightBorder", "RightMargin",
            "Split", "TableBorder", "TopBorder", "TopMargin"
        };
        Object[] values = {
            thinBlack, Integer.valueOf(0), Short.valueOf(com.sun.star.text.HoriOrientation.FULL),
            Boolean.TRUE, thinBlack, Integer.valueOf(0), Short.valueOf((short) 100),
            Boolean.FALSE, thinBlack, Integer.valueOf(0), Boolean.valueOf(split), border,
            thinBlack, Integer.valueOf(0)
        };
        XMultiPropertySet multi = UnoRuntime.queryInterface(XMultiPropertySet.class, props);
        boolean setTogether = false;
        if (multi != null) {
            try {
                multi.setPropertyValues(names, values);
                setTogether = true;
            } catch (Exception bulkUnavailable) {
                // Fall through: a producer can reject a batch that its individual setters accept.
            }
        }
        if (!setTogether) {
            for (int i = 0; i < names.length; i++) {
                setQuietly(props, names[i], values[i]);
            }
        }
    }

    /** Writes a property if the object has it: a table of one producer lacks what another has. */
    private static void setQuietly(XPropertySet props, String name, Object value) {
        try {
            props.setPropertyValue(name, value);
        } catch (Exception notThere) {
            // a property this table does not carry: nothing to set
        }
    }

    /** The listings of the document as they stand now, with the title above each. */
    private static List<Listing> collectListings(final ListingParts.Elements elements,
            final TitlePage titlePage) throws Exception {
        return ListingParts.collect(elements, continuationOf(elements),
                new ListingParts.TitleLookup() {
                    public Paragraph titleAt(int index) throws Exception {
                        return titleAbove(elements.paragraphs, index, titlePage);
                    }
                });
    }

    /** The "Продолжение листинга N" rule as the rest of the step asks it. */
    private static ListingParts.Continuation continuationOf(final ListingParts.Elements elements) {
        return new ListingParts.Continuation() {
            public boolean is(Paragraph p) {
                return isContinuation(p);
            }
        };
    }

    /** The title above the table that stands at {@code index}: the paragraph just above it. */
    private static Paragraph titleAbove(List<Paragraph> sequence, int index, TitlePage titlePage)
            throws Exception {
        for (int i = index - 1; i >= 0; i--) {
            Paragraph p = sequence.get(i);
            if (p == null) {
                return null;        // another table: this listing has no title of its own
            }
            if (isContinuation(p)) {
                continue;           // the line of a part above: the title, if any, is above it
            }
            return isTitle(p, titlePage) ? p : null;
        }
        return null;
    }

    /**
     * Takes away the old continuation labels after their page parts have been joined. This is
     * called only after {@link #hasPageLayout} confirmed that the page scan can write replacements.
     */
    private static void removeStaleContinuations(XTextDocument doc, TitlePage titlePage)
            throws Exception {
        // A paragraph handle is a live Writer object, not a durable value: find the last stale
        // marker in a fresh enumeration, remove just that one, then enumerate again before
        // touching another. The number of markers goes down on every pass; the guard catches a
        // producer that refuses to remove or clear a paragraph rather than looping on it.
        int previous = Integer.MAX_VALUE;
        while (true) {
            List<Paragraph> sequence = ListingParts.elements(doc).paragraphs;
            int index = -1;
            int stale = 0;
            for (int i = sequence.size() - 1; i >= 0; i--) {
                Paragraph p = sequence.get(i);
                if (p == null || !isContinuation(p) || titlePage.contains(p.range())) {
                    continue;
                }
                index = i;
                stale++;
            }
            if (stale == 0) {
                return;
            }
            if (stale >= previous) {
                throw new IllegalStateException("Could not remove stale listing continuation");
            }
            previous = stale;
            removeParagraph(doc, sequence, index);
        }
    }

    /**
     * Removes a continuation paragraph without moving left across a table anchor. In Writer, the
     * table has no character of its own in the body text: moving left from the start of the
     * paragraph after a table can select the table node, and replacing it empties that table.
     * Clear the paragraph's own text and, only when another paragraph follows directly, remove
     * its paragraph break by joining forward. A required paragraph next to a table is left empty.
     */
    private static void removeParagraph(XTextDocument doc, List<Paragraph> sequence, int index)
            throws Exception {
        Paragraph p = sequence.get(index);
        XText text = p.range().getText();
        int next = index + 1;
        Paragraph below = next < sequence.size() ? sequence.get(next) : null;
        if (below == null) {
            // The paragraph is followed by a table, or is the final paragraph the text requires.
            // Its text is the only thing to remove; its boundary cannot safely be taken away.
            p.range().setString("");
            return;
        }
        String style = below.styleName();
        XTextCursor originalBelow = text.createTextCursorByRange(below.range());
        XPropertySet belowProperties = UnoRuntime.queryInterface(XPropertySet.class, originalBelow);
        XPropertyState belowState = UnoRuntime.queryInterface(XPropertyState.class, originalBelow);
        com.sun.star.beans.PropertyState breakState = null;
        Object breakValue = null;
        try {
            breakState = belowState == null ? null : belowState.getPropertyState("BreakType");
            breakValue = belowProperties == null ? null : belowProperties.getPropertyValue("BreakType");
        } catch (Exception noBreakProperty) {
            // A producer may not expose paragraph breaks as a property of its cursor.
        }
        XTextCursor cursor = text.createTextCursorByRange(p.range().getStart());
        cursor.gotoRange(below.range().getStart(), true);
        cursor.setString("");
        XPropertySet joined = UnoRuntime.queryInterface(XPropertySet.class, cursor);
        if (joined != null && style != null
                && !style.equals(joined.getPropertyValue("ParaStyleName"))) {
            joined.setPropertyValue("ParaStyleName", style);
        }
        XPropertyState joinedState = UnoRuntime.queryInterface(XPropertyState.class, cursor);
        if (joinedState != null && breakState != null) {
            if (breakState.equals(com.sun.star.beans.PropertyState.DEFAULT_VALUE)) {
                joinedState.setPropertyToDefault("BreakType");
            } else if (breakState.equals(com.sun.star.beans.PropertyState.DIRECT_VALUE)) {
                joined.setPropertyValue("BreakType", breakValue);
            }
        }
    }

    /**
     * A cursor at the place the table hangs at, as the table's own anchor gives it.
     *
     * In Writer a table's anchor is a range of the text that stands for the table, and the text
     * refuses to make a cursor at it: "Invalid text range". The anchor of a table is built from
     * the format of the table, and the position it holds is the table node of the document, which
     * carries no characters. That refusal is the error the step stopped at on the user's document,
     * after four hundred lines of code had been styled — the first title it tried to write.
     *
     * Returns null when the range cannot be made into a cursor, so that the caller can fall back
     * on {@link #placeBeforeTable} or {@link #placeUnderTable}.
     */
    private static XTextCursor anchoredPlace(XTextDocument doc, XTextTable table) {
        try {
            XTextRange anchor = com.example.officeformatter.util.ListingTables.anchor(table);
            if (anchor == null) {
                return null;
            }
            XTextCursor at = textOfPlace(doc, anchor).createTextCursorByRange(anchor);
            at.collapseToStart();
            return at;
        } catch (Exception refused) {
            return null;    // "Invalid text range": the producer does not make a cursor there
        }
    }

    /**
     * The place in the text directly above the table, for a producer that will not make a cursor at
     * the table's anchor: the end of the paragraph that stands above the table.
     *
     * The elements of the text are its paragraphs and its tables, in the order they are laid out,
     * and the last paragraph before the table is the text that stands above it. A line written at
     * the end of that paragraph, with the break in front of it, is a paragraph of its own between
     * that text and the table — the line above the table.
     *
     * Returns null when no paragraph stands above the table: there is no text to write into.
     */
    private static XTextCursor placeBeforeTable(XTextDocument doc, XTextTable table) throws Exception {
        XText text = doc.getText();
        com.sun.star.container.XEnumerationAccess access =
                UnoRuntime.queryInterface(com.sun.star.container.XEnumerationAccess.class, text);
        if (access == null) {
            return null;
        }
        com.sun.star.container.XEnumeration enumeration = access.createEnumeration();
        XTextRange above = null;
        while (enumeration.hasMoreElements()) {
            Object element = enumeration.nextElement();
            XTextTable found = UnoRuntime.queryInterface(XTextTable.class, element);
            if (found != null) {
                if (!UnoRuntime.areSame(found, table)) {
                    above = null;   // another table stands right above: no paragraph does
                    continue;
                }
                return above == null ? null : text.createTextCursorByRange(above.getEnd());
            }
            XTextRange paragraph = UnoRuntime.queryInterface(XTextRange.class, element);
            if (paragraph != null) {
                above = paragraph;
            }
        }
        return null;
    }

    /**
     * The place in the text directly below the table, for a producer that will not make a cursor at
     * the table's anchor: the start of the paragraph that follows the table.
     *
     * A line written there, with the break in front of it, is a paragraph of its own between the
     * table and the text below it. The parts of a listing are written one after another, each
     * directly below the one above, and the line that announces a part is put in with this place.
     *
     * Returns null when the table ends the text: there is no paragraph below it to write into.
     */
    /** Uses the scan's unchanged top-level snapshot before falling back to another document walk. */
    private static XTextCursor placeUnderTable(XTextDocument doc, XTextTable table,
            ListingParts.Elements elements, int tableIndex) throws Exception {
        for (int i = tableIndex + 1; i < elements.paragraphs.size(); i++) {
            Paragraph paragraph = elements.paragraphs.get(i);
            if (paragraph == null) {
                break; // another non-paragraph may be a cursor place on this producer
            }
            try {
                return doc.getText().createTextCursorByRange(paragraph.range().getStart());
            } catch (Exception staleSnapshot) {
                break;
            }
        }
        return placeUnderTable(doc, table);
    }

    private static XTextCursor placeUnderTable(XTextDocument doc, XTextTable table) throws Exception {
        XText text = doc.getText();
        com.sun.star.container.XEnumerationAccess access =
                UnoRuntime.queryInterface(com.sun.star.container.XEnumerationAccess.class, text);
        if (access == null) {
            return null;
        }
        com.sun.star.container.XEnumeration enumeration = access.createEnumeration();
        while (enumeration.hasMoreElements()) {
            Object element = enumeration.nextElement();
            XTextTable found = UnoRuntime.queryInterface(XTextTable.class, element);
            if (found == null || !UnoRuntime.areSame(found, table)) {
                continue;
            }
            while (enumeration.hasMoreElements()) {
                XTextRange paragraph = UnoRuntime.queryInterface(XTextRange.class,
                        enumeration.nextElement());
                if (paragraph != null) {
                    return text.createTextCursorByRange(paragraph.getStart());
                }
            }
            return null;    // the table ends the text
        }
        return null;
    }

    // ---- the paragraphs of the listings ----

    /**
     * A listing gets a line of its own, "Листинг N — Наименование", above its first line. The
     * name is taken from the paragraph above only where that paragraph is a title of this
     * listing already, written by hand or left by an earlier run of the step: the step names no
     * paragraph of its own, so a paragraph that belongs to the text keeps its place and its
     * words.
     */
    /**
     * True for a paragraph without text: nothing but spaces, tabs and the blank characters an
     * empty line of a document converted from Word keeps. A non-breaking space is the one such
     * character that matters: {@code String.trim} does not take it off and
     * {@code Character.isWhitespace} does not count it as blank, so an "empty" line holding one
     * would be taken for a line of the text — it would end the listing, and the lines below it
     * would become a listing of their own with a number of their own.
     */
    private static boolean isBlank(Paragraph p) {
        String text = p.text();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!Character.isWhitespace(c) && c != '\u00A0' && c != '\u2007' && c != '\u202F'
                    && c != '\u200B' && c != '\uFEFF') {
                return false;
            }
        }
        return true;
    }

    private static boolean isContinuation(Paragraph p) {
        return CONTINUATION.matcher(p.text()).find();
    }

    // ---- the titles ----

    /**
     * True if the paragraph above a listing is that listing's title already: it begins with the
     * word "Листинг", it does not belong to the listing itself, and it is not something else that
     * may stand above a listing — a heading, a list item, an entry of the table of contents, an
     * empty paragraph, a paragraph on the title page.
     *
     * A paragraph of ordinary text is never taken, even a short one in one line: the step cannot
     * tell it from a sentence of the text, and naming it would take the sentence out of the
     * text. The author writes the title, or leaves the name empty for the step to fill in.
     */
    private static boolean isTitle(Paragraph p, TitlePage titlePage) throws Exception {
        String text = p.text().trim();
        if (text.isEmpty() || p.isInList() || titlePage.contains(p.range())) {
            return false;
        }
        // The style the paragraph is of, with the automatic style Writer makes of a paragraph the
        // moment anything is written to it looked through: a line of code may begin with the word
        // too ("Листинг 3 — ..." printed by the program), and the characters of the code carry a
        // character style, so the paragraph gets a style of its own as soon as a highlight goes.
        // That style is made from the style of the code, and the line is still a line of code.
        String applied = p.appliedStyle();
        if (StyleNames.PARA_LISTING.equals(applied)
                || (StyleNames.isHeadingLike(applied) && !StyleNames.PARA_LISTING_TITLE.equals(applied))
                || applied.startsWith("Contents")) {
            return false;
        }
        return TITLE_START.matcher(text).find();
    }

    /** Makes a title line of the listing's own, with the number of the place the listing holds. */
    private void rewriteTitle(Paragraph title, int number) throws Exception {
        String text = title.text();
        int consumed = 0;
        Matcher word = TITLE_START.matcher(text);
        if (word.find()) {
            consumed = word.end();
            Matcher digits = TITLE_NUMBER.matcher(text.substring(consumed));
            digits.find();
            consumed += digits.end();
            Matcher separator = TITLE_SEPARATOR.matcher(text.substring(consumed));
            separator.find();
            consumed += separator.end();
        }

        String newPrefix = prefix(number);
        if (!text.startsWith(newPrefix)) {
            title.replaceLeading(consumed, newPrefix);
        }
        title.stripTrailingPeriod();
        title.setStyleKeepingEmphasis(StyleNames.PARA_LISTING_TITLE);
        title.resetDirectFormatting(DirectFormatting.TITLE);
        // The words a title keeps from the paragraph it was written in may carry a character
        // style of their own (the "Source Text" of the code it stood in, for one). That style
        // stays on the characters through every reset above, and its font would win over the one
        // of the style of the title: the title is left in the style of the title alone.
        title.clearCharacterStyles();
    }

    /** "Листинг 3 — ": the start of a title line, the name of the listing to follow it. */
    private static String prefix(int number) {
        return "Листинг " + number + " " + EM_DASH + " ";
    }

    private static String continuation(int number) {
        return "Продолжение листинга " + number;
    }

    /**
     * Inserts a paragraph with the given text directly above the position a cursor stands at,
     * which must be the start of a line, or the place where a line is cut by a page break.
     *
     * The text is written at the position first, and the paragraph break goes after it: the text
     * makes the upper of the two paragraphs, and the line goes on below it. This way the write
     * is checked before the break is made — the cursor used spans the text it has just written,
     * so it can be read back — and only a write that took is turned into a paragraph of its own.
     * A paragraph made by splitting first and the text written into it afterwards was left empty
     * in LibreOffice, and there is nothing to check in that order.
     */
    private XTextCursor insertAbove(XTextDocument doc, XTextCursor atPlace, String content)
            throws Exception {
        return insertAbove(doc, atPlace, content, false);
    }

    /**
     * The same, with the break put in front of the line when the caller asks for it.
     *
     * A line written at the start of a paragraph and broken after it becomes that paragraph, and
     * the text the paragraph held goes below the line — that is a line put above the text. Where
     * the position is the end of a paragraph the line would stay inside it, the last line of the
     * text above; the break in front of the line is what parts the two, and it is what a line put
     * under a table, at the start of the paragraph below it, needs.
     */
    private XTextCursor insertAbove(XTextDocument doc, XTextCursor atPlace, String content,
            boolean aboveTheText) throws Exception {
        XText text = atPlace.getText();
        atPlace.collapseToStart();
        if (aboveTheText && !startsParagraph(atPlace)) {
            // The position is the end of a paragraph: the line stands between that text and what
            // comes below it, so the break goes in front of the line first, and the cursor stays
            // where it is — at the start of the paragraph the break made, which is the line's own.
            text.insertControlCharacter(atPlace, ControlCharacter.PARAGRAPH_BREAK, false);
            text.insertString(atPlace, content, true);
            if (!content.equals(atPlace.getString())) {
                insertAboveTheLongWay(doc, text, atPlace, content);
                return atPlace;
            }
            styleAsTitle(doc, atPlace, content);
            return atPlace;
        }
        if (aboveTheText) {
            // The position is the start of a paragraph: the line is made a paragraph of its own,
            // and the text at the position is pushed below it. The write goes in first — a
            // paragraph made before the write is left empty by LibreOffice — and the break after it
            // cuts the two apart.
            text.insertString(atPlace, content, true);
            if (!content.equals(atPlace.getString())) {
                insertAboveTheLongWay(doc, text, atPlace, content);
                return atPlace;
            }
            atPlace.collapseToEnd();
            text.insertControlCharacter(atPlace, ControlCharacter.PARAGRAPH_BREAK, false);
            atPlace.goLeft((short) 1, false);
            styleAsTitle(doc, atPlace, content);
            return atPlace;
        }
        text.insertString(atPlace, content, true);
        if (!content.equals(atPlace.getString())) {
            insertAboveTheLongWay(doc, text, atPlace, content);
            return atPlace;
        }
        atPlace.collapseToEnd();
        text.insertControlCharacter(atPlace, ControlCharacter.PARAGRAPH_BREAK, false);
        atPlace.goLeft((short) 1, false);
        styleAsTitle(doc, atPlace, content);
        return atPlace;
    }

    /** True if the position a cursor stands at is the start of its paragraph. */
    private static boolean startsParagraph(XTextCursor atPlace) throws Exception {
        XTextCursor at = atPlace.getText().createTextCursorByRange(atPlace);
        com.sun.star.text.XParagraphCursor paragraph = UnoRuntime.queryInterface(
                com.sun.star.text.XParagraphCursor.class, at);
        if (paragraph == null) {
            return false;
        }
        paragraph.gotoStartOfParagraph(true);
        return at.getString().isEmpty();
    }

    /**
     * The same, made by splitting the line first and writing into the new paragraph afterwards.
     * Used when the write at the position did not take. The text is then looked for in the
     * document: a line that ends up without the text it should carry is reported rather than
     * left in the document.
     */
    private void insertAboveTheLongWay(XTextDocument doc, XText text, XTextCursor atPlace, String content)
            throws Exception {
        Paragraph at = Paragraph.at(doc, atPlace);
        if (at.text().startsWith(content)) {
            at.removeLeading(content.length()); // the write that did not take left the text behind
        }
        text.insertControlCharacter(atPlace, ControlCharacter.PARAGRAPH_BREAK, false);
        atPlace.goLeft((short) 1, false);
        Paragraph above = Paragraph.at(doc, atPlace);
        text.insertString(text.createTextCursorByRange(above.range().getStart()), content, false);

        List<Paragraph> sequence = Paragraph.topLevelSequence(doc);
        for (int i = 1; i < sequence.size(); i++) {
            if (sequence.get(i) != null && UnoRuntime.areSame(sequence.get(i).range(), above.range())) {
                Paragraph previous = sequence.get(i - 1);
                if (previous != null && content.equals(previous.text())) {
                    styleAsTitle(doc, text.createTextCursorByRange(previous.range().getStart()),
                            content);
                    return;
                }
                break;
            }
        }
        throw new IllegalStateException(
                "ListingsStep: the line \"" + content + "\" could not be put above a listing");
    }

    /**
     * Styles a title or continuation line on the paragraph the cursor stands in.
     *
     * The line was written into a paragraph of the code, and a paragraph written to keeps what it
     * had: the font, the size, the colour and the highlighting of the code, a character style of
     * the code, and any emphasis the author gave it. None of that belongs to a title, so all of it
     * goes, and the style of the title is what the line is left in — as it is when a title written
     * by hand is rewritten. In split mode a continuation is kept with the next table part, but an
     * initial title is not: keeping it with a single-row table can move every line of the listing.
     */
    private void styleAsTitle(XTextDocument doc, XTextCursor atPlace, String content)
            throws Exception {
        XPropertySet paragraph = UnoRuntime.queryInterface(XPropertySet.class, atPlace);
        paragraph.setPropertyValue("ParaStyleName", StyleNames.PARA_LISTING_TITLE);
        // Clear the property copied from the source paragraph; the style supplies the title-mode
        // default, and a continuation below gets its own keep-with-next after formatting is reset.
        UnoRuntime.queryInterface(XPropertyState.class, atPlace).setPropertyToDefault("ParaKeepTogether");
        // The paragraph the cursor stands in is the line: the break was put in after the text, so
        // the line is a paragraph of its own, and nothing else is written in it.
        XParagraphCursor line = UnoRuntime.queryInterface(XParagraphCursor.class,
                atPlace.getText().createTextCursorByRange(atPlace));
        line.gotoStartOfParagraph(false);
        line.gotoEndOfParagraph(true);
        Paragraph titled = Paragraph.at(doc, (XTextCursor) line);
        titled.clearCharacterStyles();
        titled.resetDirectFormatting(DirectFormatting.TITLE);
        if (shortListing == ShortListing.SPLIT && content.startsWith("Продолжение листинга")) {
            // A continuation marks a part that begins a new page. Keep that marker with its first
            // code row even though the initial listing title is allowed to share the prior page.
            titled.own().setPropertyValue("ParaKeepTogether", Boolean.TRUE);
        }
    }

    private void insertAbove(XTextDocument doc, Paragraph line, String content) throws Exception {
        insertAbove(doc, line.range().getText().createTextCursorByRange(line.range().getStart()), content);
    }

    // ---- the references ----

    /** Highlights each "листинг N" in the running text; removes the marks of an earlier run first. */
    /** Marks the references to listings; says how many paragraphs carry one. */
    private int markReferences(XTextDocument doc) throws Exception {
        int references = 0;
        for (Paragraph p : Paragraph.topLevel(doc)) {
            String style = p.styleName();
            if (style.startsWith("Contents") || p.hasStyle(StyleNames.PARA_LISTING)
                    || p.hasStyle(StyleNames.PARA_LISTING_TITLE) || isContinuation(p)) {
                continue;
            }
            p.clearCharacterStyle(StyleNames.CHAR_LISTING_REFERENCE);

            String text = p.text();
            if (TITLE_START.matcher(text).find()) {
                continue; // a title defines a listing, it does not refer to one
            }
            Matcher m = REFERENCE.matcher(text);
            boolean marked = false;
            while (m.find()) {
                p.applyCharacterStyle(m.start(), m.end() - m.start(), m.group(), StyleNames.CHAR_LISTING_REFERENCE);
                marked = true;
            }
            if (marked) {
                references++;
            }
        }
        return references;
    }

    // ---- the continuation paragraphs ----

    /**
     * Removes the paragraph at {@code index} of the sequence, with its text; false if there was
     * no neighbouring paragraph to join it with, and it is still there.
     *
     * The paragraph below keeps its own formatting: the text goes first, so that the empty
     * paragraph gives its formatting up when it is joined to the next one. Where there is no
     * paragraph below (a table follows, or the end of the document), the paragraph is joined to
     * the one above instead.
     */
    private static boolean remove(List<Paragraph> sequence, int index) throws Exception {
        Paragraph p = sequence.get(index);
        Paragraph above = index > 0 ? sequence.get(index - 1) : null;
        Paragraph below = index + 1 < sequence.size() ? sequence.get(index + 1) : null;
        if (above == null && below == null) {
            return false; // the only paragraph of the text: there is nothing to join it with
        }

        XText text = p.range().getText();
        XTextCursor cursor = text.createTextCursorByRange(p.range());
        cursor.setString("");
        if (below != null) {
            String style = below.styleName();
            cursor.gotoRange(below.range().getStart(), true); // the break that ends the paragraph
            cursor.setString("");
            // If the empty paragraph is the one that survived the join, it still has its style.
            XPropertySet joined = UnoRuntime.queryInterface(XPropertySet.class, cursor);
            if (!style.equals(joined.getPropertyValue("ParaStyleName"))) {
                joined.setPropertyValue("ParaStyleName", style);
            }
            return true;
        }
        if (above != null) {
            cursor.gotoRange(above.range().getEnd(), false);
            cursor.gotoRange(p.range().getEnd(), true);       // the break that starts the paragraph
            cursor.setString("");
            return true;
        }
        return false;
    }

    /**
     * Puts the continuation paragraphs where the listings run over the pages.
     *
     * The walk goes down the document once, from the first listing to the last, and puts a line
     * above every part of a listing that begins a page. A line put in at the top of a page takes
     * a line of room from the part below it, so the line it was put in for moves down — and only
     * down. A part that was put right is therefore never wrong again, and the walk goes on below
     * it rather than reading the pages from the start. That is what makes this cheap: one reading
     * of the pages, not one per line, and no pass that undoes the work of the pass before it.
     *
     * A line is never given a second continuation: if one stands above it already, the walk has
     * been here, and the line is as right as it can be. That is also what makes the walk end —
     * a line that keeps being pushed onto a new page by the line put in above it would otherwise
     * be given a line for ever.
     */

    /**
     * Tests page-layout access before a listing's existing page parts are joined or their labels
     * can be discarded. Without this, a hidden document loses its only continuation markers.
     */
    private static boolean hasPageLayout(XTextDocument doc) throws Exception {
        Pages pages = null;
        try {
            pages = Pages.of(doc);
            return pages != null && pages.hasUsableLayout();
        } catch (com.sun.star.uno.RuntimeException noLayout) {
            return false;
        } finally {
            if (pages != null) {
                pages.restore();
            }
        }
    }

    private boolean paginate(XTextDocument doc, TitlePage titlePage)
            throws Exception {
        try {
            Pages pages = Pages.of(doc);
            if (pages == null) {
                return false; // no view: leave existing continuation markers alone
            }
            try {
                if (!pages.hasUsableLayout()) {
                    return false; // no page starts: leave existing continuation markers alone
                }
                if (shortListing == ShortListing.SPLIT) {
                    keepTitleWithFirstCodeWhenNothingFits(doc, pages, titlePage);
                    // The title check may have moved a title and refreshed the page snapshot from
                    // that later point. The paginator below scans from the document's first
                    // listing, so rewind its forward-only page cache after the preflight pass.
                    // Otherwise pages before the last moved title collapse onto that checkpoint,
                    // and those earlier listings are mistaken for single-page listings.
                    pages.refresh(null);
                }
                // The listing that runs over a page break is cut there: the part that begins the
                // new page gets a row of its own in the table, and the line of the break is a
                // boundary line between the two rows. After each cut, the new part is the first
                // place that can need another cut: the completed parts above it cannot run over a
                // page any more. Resume there instead of scanning those same lines on every round.
                // One round makes one cut, because a cut pushes what follows it down the page:
                // the rounds are the pages of the longest listing, and a listing of ten pages
                // takes ten of them. The walk stops as soon as it finds nothing left to cut, and
                // the limit is only a guard against a document that never settles.
                PaginationScan resume = null;
                for (int round = 0; round < MAX_ROUNDS; round++) {
                    // Pages.of() read the current layout, which is still valid for the first pass.
                    // After a cut, the scan resumes below it; earlier page starts cannot affect it.
                    if (round > 0) {
                        pages.changed(resume == null ? null : resume.refreshFrom);
                    }
                    PaginationScan next;

                    next = splitAcrossPages(doc, pages, titlePage, resume);

                    if (next == null) {
                        break;
                    }
                    resume = next;
                }
            } finally {
                pages.restore();
            }
            return true;
        } catch (com.sun.star.uno.RuntimeException noLayout) {
            // The window does not lay the document out (hidden, a dialog...): keep old markers.
            return false;
        }
    }

    /**
     * In split mode a title must not keep its one-row table as a block: that can carry an entire
     * listing to the next page even when code would fit beside the preceding listing. Keep the
     * title with the code only if layout shows that no first code paragraph can share its page.
     */
    private void keepTitleWithFirstCodeWhenNothingFits(XTextDocument doc, Pages pages,
            TitlePage titlePage) throws Exception {
        ListingParts.Elements elements = ListingParts.elements(doc);
        for (Listing listing : collectListings(elements, titlePage)) {
            if (listing.title == null) {
                continue;
            }
            List<Paragraph> code = com.example.officeformatter.util.ListingTables.paragraphsOf(
                    doc, listing.firstPart());
            if (code.isEmpty()) {
                continue;
            }
            int titlePageNumber = pages.pageOf(listing.title.range().getStart());
            int codePageNumber = pages.pageOf(code.get(0).range().getStart());
            if (titlePageNumber >= codePageNumber) {
                continue; // the title already shares the page with code, or is not above it
            }
            XPropertySet properties = listing.title.own();
            if (properties != null) {
                properties.setPropertyValue("ParaKeepTogether", Boolean.TRUE);
                // The title now moves with the code when no first line fits; later page queries
                // must use Writer's reflowed layout, not the one the title just changed.
                pages.changed(listing.title.range().getStart());
            }
        }
    }

    // ---- the mode: is a short listing cut, or kept whole ----

    /**
     * True if a page break may fall inside this listing: the mode the step was asked for, and the
     * length of the listing.
     *
     * In {@link ShortListing#SPLIT} every listing may be cut, which is what the step has always
     * done. In {@link ShortListing#WHOLE} a listing short enough to stand on one page is held
     * whole: its table is a table Writer will not spread over two pages, so a listing that has
     * room to begin at the foot of a page and not to end there goes to the next page, and the room
     * it leaves stands empty. A listing of more lines than a page takes is cut wherever the pages
     * fall, in both modes: holding it could not keep it whole anyway, and a table that may not be
     * split and is taller than the page is laid out past the bottom of it — its last lines are
     * lost from the printed page, which is worse than a cut.
     *
     * A listing an earlier run cut into parts is joined back into one cell before this is asked,
     * so it is the whole of the listing that is measured: a short one is held, and a long one —
     * the one that had to be cut — is cut again.
     */
    private boolean splittable(Listing listing) throws Exception {
        return !held(listing);
    }

    /**
     * True if this listing is kept whole: the mode of the step asks for it, and the listing is
     * short enough to stand on one page.
     */
    private boolean held(Listing listing) throws Exception {
        return shortListing == ShortListing.WHOLE && canBeHeld(listing);
    }

    /**
     * True if the listing is short enough to stand on one page: only such a one is held whole.
     *
     * A listing of more lines than a page takes is left to the page breaks in both modes: holding
     * it could not keep it whole, and a table that may not be split and is taller than the page is
     * laid out past the bottom of it. A part of a listing that is still in more parts than one is
     * a page of code by its nature and is never held.
     */
    private static boolean canBeHeld(Listing listing) throws Exception {
        if (listing.isSplit()) {
            return false;
        }
        long lines = 0;
        for (XTextTable part : listing.parts) {
            lines += com.example.officeformatter.util.ListingTables.rowsOfCell(part);
        }
        return lines <= LINES_ON_A_PAGE;
    }

    /**
     * Sets the lines of every cell of a listing one to a paragraph, where the code arrived as one
     * paragraph with a break inside it, and says how many cells were spread.
     *
     * A line break inside a paragraph of a cell is what a paste from an editor leaves, and what a
     * document written before there were listings holds: the code is there, but the step reads the
     * lines of a listing as the paragraphs of the cell, so a cell of one paragraph is one line as
     * far as the step can tell — it is never cut where a page ends, and a page break falls inside
     * the one paragraph with nothing the step can do about it.
     */
    private static int spreadCellLines(XTextDocument doc) throws Exception {
        int spread = 0;
        for (XTextTable table : com.example.officeformatter.util.ListingTables.listings(doc)) {
            for (Paragraph p : com.example.officeformatter.util.ListingTables.paragraphsOf(doc, table)) {
                if (!oneLine(p.text())) {
                    spreadLine(doc, p);
                    spread++;
                }
            }
        }
        return spread;
    }

    /** True if the text of a paragraph holds no break: it is one line of the code already. */
    private static boolean oneLine(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (isBreak(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * True for a character that ends a line inside a paragraph: the line break of Writer, and the
     * paragraph and line breaks a document converted from Word keeps in its text.
     */
    private static boolean isBreak(char c) {
        return c == '\n' || c == '\r' || c == '\u000B' || c == '\u2028';
    }

    /** The lines of a text, one for each line break in it; the text without a break is one line. */
    private static List<String> linesOfText(String text) {
        List<String> lines = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                continue;       // the pair is one break: the newline below ends the line
            }
            if (!isBreak(c)) {
                current.append(c);
                continue;
            }
            lines.add(current.toString());
            current.setLength(0);
        }
        lines.add(current.toString());
        return lines;
    }

    /**
     * Turns one paragraph of a cell into a paragraph per line of the code, the first line staying
     * in the paragraph it was in. The lines below it are written as paragraphs of the cell, with
     * the formatting the style of the code gives them and none of their own.
     */
    private static void spreadLine(XTextDocument doc, Paragraph p) throws Exception {
        List<String> lines = linesOfText(p.text());
        XText text = p.range().getText();
        XTextCursor whole = text.createTextCursorByRange(p.range());
        whole.setString(lines.get(0));
        // The lines below the first go in from the end of the line that is left, one paragraph at
        // a time: the break makes the paragraph, and the text is written into it.
        XTextCursor at = text.createTextCursorByRange(p.range().getStart());
        at.goRight((short) lines.get(0).length(), false);
        for (int i = 1; i < lines.size(); i++) {
            text.insertControlCharacter(at, ControlCharacter.PARAGRAPH_BREAK, false);
            if (!lines.get(i).isEmpty()) {
                text.insertString(at, lines.get(i), false);
            }
        }
    }

    /**
     * Cuts the first listing table that runs over a page break, and returns the part to resume at
     * on the next round. Completed parts before it are not scanned again; later listings are still
     * visited if this part has no more breaks.
     *
     * A table of one row whose cell holds more lines than the page can take is laid out across the
     * break: the first part of it on one page, the rest on the page after. The step gives the rest
     * a row of its own — a row that begins with a page break — so that each page of the listing
     * stands in a cell of its own, with the "Продолжение листинга N" line above the table of the
     * later page rather than inside it.
     *
     * The cell is one text, so the cut is made in the text: the first character that is laid out on
     * the next page is found by the layout, the paragraph it is in is broken there, and what
     * follows is moved into the row below.
     *
     * @return the number of the listing whose latest continuation part is the next checkpoint,
     *         or null when no further cut was made
     */
    private PaginationScan splitAcrossPages(XTextDocument doc, Pages pages, TitlePage titlePage,
            PaginationScan resume) throws Exception {
        ListingParts.Elements elements;

        elements = ListingParts.elements(doc);

        List<Paragraph> sequence = elements.paragraphs;
        int firstIndex = 0;
        int number = 0;
        boolean resumed = false;
        if (resume != null) {
            for (int i = 0; i < sequence.size(); i++) {
                if (elements.tableAt(i) == null) {
                    continue;
                }
                // A generated continuation paragraph carries the listing number, and stands
                // immediately above its part. The last part with this number is the checkpoint.
                // This survives UNO producers that return a different proxy for the same table.
                if (continuationOfPart(elements, i)
                        && numberOf(elements, i, -1) == resume.listingNumber) {
                    firstIndex = i;
                    number = resume.listingNumber;
                    resumed = true;
                }
            }
        }
        for (int i = firstIndex; i < sequence.size(); i++) {
            if (sequence.get(i) != null) {
                continue;
            }
            XTextTable table = elements.tableAt(i);
            if (table == null) {
                continue;
            }
            // A part this walk has cut already begins a page by its continuation line. The table
            // below such a line is the rest of the listing above it, and it is cut by the pages
            // exactly as the first part is: a listing of four pages stands in four parts, not in
            // a first page and one cell over every page after it. The number it carries is the
            // number of that listing, and it is the number the line above the next part gets.
            if (resumed && i == firstIndex) {
                // This is the part made by the previous cut; its listing number was saved with it.
            } else if (continuationOfPart(elements, i)) {
                // The parts of one listing all carry the number of that listing, and the line
                // above the part cut here says the same number again.
                number = numberOf(elements, i, number);
            } else {
                // A listing is numbered by the order it stands in, and only a part that begins a
                // listing is a listing of its own.
                number++;
            }
            // A table that may not be split is a table the mode holds whole: the page it stands on
            // takes it as one piece, or none of it, and no work of this walk may cut it. Its
            // "Split" is FALSE for exactly that reason, and a listing of more lines than a page
            // takes is never held, so a long listing is still cut where its pages fall.
            if (Boolean.FALSE.equals(ListingParts.properties(table).getPropertyValue("Split"))) {
                continue;
            }
            List<Paragraph> lines;

            lines = com.example.officeformatter.util.ListingTables.paragraphsOf(doc, table);

            int splitAt = -1;
            int previousEndPage = -1; // reuse the preceding line's end-page result
            for (int line = 0; line < lines.size(); line++) {
                Paragraph p = lines.get(line);
                XTextRange start = p.range().getStart();
                XTextRange end = p.range().getEnd();
                int startPage = pages.pageOf(start);
                int endPage = pages.pageOf(end);
                if (startPage != endPage && line > 0) {
                    // This line runs over the break: it is wrapped, and its second half is on the
                    // later page. The whole line goes to the later part rather than being cut in
                    // two — a line of code broken in the middle is not the code the author wrote,
                    // and the parts of a listing are joined back into one cell on the next run:
                    // the halves of a line would then be two lines of it.
                    splitAt = line;
                    break;
                }
                // The line above ended on an earlier page than this one begins: everything from
                // here on is on the later page.
                if (line > 0 && startPage > previousEndPage) {
                    splitAt = line;
                    break;
                }
                previousEndPage = endPage;
            }
            if (splitAt <= 0 || splitAt >= lines.size()) {
                continue;
            }
            // A continued part may begin at a page boundary with just one line on the preceding
            // page. Cutting again after that single line makes Writer's empty cell tail and the
            // moved text overlap in some layouts; leave this part intact rather than risk losing
            // its remaining code on a second cut.
            if (splitAt == 1 && continuationOfPart(elements, i)) {
                continue;
            }
            // A cell always holds one paragraph, so the lines of a part are followed by the empty
            // one the cell ends with. That line is no part of the listing: a split that would move
            // nothing but empty lines leaves the table as it is, or every round of this walk would
            // cut the same listing again.
            boolean carriesCode = false;
            for (int line = splitAt; line < lines.size(); line++) {
                if (!isBlank(lines.get(line))) {
                    carriesCode = true;
                    break;
                }
            }
            if (!carriesCode) {
                continue;
            }
            // A part that would hold nothing but an empty line is no part of the listing: the cut
            // is not made, and the whole listing stands on the page its last line is laid out on.
            // The cell of a part always holds one paragraph, and a cut that left it empty would
            // put a table of one empty line above the part on the next run — a part with no code
            // in it, and a title over it where the listing names nothing.
            boolean keepsCode = false;
            for (int line = 0; line < splitAt; line++) {
                if (!isBlank(lines.get(line))) {
                    keepsCode = true;
                    break;
                }
            }
            if (!keepsCode) {
                continue;
            }
            XTextRange refreshFrom;

            refreshFrom = splitTable(doc, elements, i, table, lines, splitAt, number);

            return new PaginationScan(number, refreshFrom);
        }
        return null;
    }

    /**
     * The number the continuation line above a table carries: the number of the listing the part
     * below it belongs to, which is the number the line above the next part gets.
     *
     * A line with no number at all — one the author wrote — leaves the count as it was, and the
     * part below it takes the number of the listing the walk is on.
     */
    private static int numberOf(ListingParts.Elements elements, int index, int number) {
        for (int i = index - 1; i >= 0; i--) {
            Paragraph p = elements.paragraphs.get(i);
            if (p == null || !isContinuation(p)) {
                return number;
            }
            Matcher digits = CONTINUATION_NUMBER.matcher(p.text());
            return digits.find() ? Integer.parseInt(digits.group(1)) : number;
        }
        return number;
    }

    /**
     * True if a "Продолжение листинга N" line stands directly above the table at an index: the
     * table is the rest of a listing that an earlier round cut, and begins a page of its own.
     */
    private static boolean continuationOfPart(ListingParts.Elements elements, int index) {
        for (int i = index - 1; i >= 0; i--) {
            Paragraph p = elements.paragraphs.get(i);
            if (p == null) {
                return false;   // another table: no continuation of this one
            }
            if (!isContinuation(p)) {
                return false;   // a title or a line of text: this table is not the rest of one
            }
            return true;
        }
        return false;
    }

    /**
     * Cuts a part of a listing in two at the line the page break falls on.
     *
     * What the listing is made of is single-cell tables, one to a part, so a part that runs over a
     * page break is cut by making another table: the table that stands there keeps the lines of the
     * page it begins on, and a new table of one cell is put below it in the text, holding the lines
     * that were carried onto the page after. The "Продолжение листинга N" line stands above that
     * new table, in the text, just as it stands above every part that begins a page.
     *
     * The new table follows the one that was cut, so a part that was cut can be found again by the
     * rule the parts of a listing are found by — the tables are adjacent or are separated only by
     * the continuation line and any blank paragraphs Writer left around it — and a second run joins
     * them back into one.
     *
     * The lines are the same lines: a line of code that a page cannot hold whole — one the text
     * of the listing is wrapped over — goes to the later part, and the part above it ends at the
     * last line that is laid out on the page. No line is ever broken in two: the parts are joined
     * back into one cell on the next run, and the halves of a line would be two lines there.
     *
     * @param number the number of the listing, for the continuation line above the new part
     */
    private XTextRange splitTable(XTextDocument doc, ListingParts.Elements elements, int tableIndex,
            XTextTable table, List<Paragraph> lines, int splitAt, int number) throws Exception {
        XModel model = UnoRuntime.queryInterface(XModel.class, doc);
        if (model == null) {
            return mutateSplitTable(doc, elements, tableIndex, table, lines, splitAt, number);
        }
        // A split batches several edits. Hold controller refreshes until the new part is complete;
        // the caller unlocks before the next layout/page scan.
        model.lockControllers();
        try {
            return mutateSplitTable(doc, elements, tableIndex, table, lines, splitAt, number);
        } finally {
            model.unlockControllers();
        }
    }

    private XTextRange mutateSplitTable(XTextDocument doc,
            ListingParts.Elements elements, int tableIndex, XTextTable table,
            List<Paragraph> lines, int splitAt, int number) throws Exception {
        // The lines of the pages after the break, as text, read before any of them is touched. The
        // empty lines a cell ends with are no lines of the code: they are the paragraph the cell
        // must have, and the ones a part written before left. Taken into the part below they open
        // it with blank lines, and the page it stands on is a page of nothing.
        //
        // An empty line of the code that stands just above the break goes with the part below it:
        // it is the empty line between the last line of the code on this page and the first one on
        // the next, and a page of code that ends in an empty line is a page whose last line is that
        // empty one. A part below opens with it, and the part above ends in its code. Cut the other
        // way round — the empty line kept above — the cell above grows a line the layout did not
        // have when the page was read, and the next run cuts the listing one line elsewhere: the
        // document never settles. This way the line is the same line, and the page it opens.
        //
        // Only an empty line at the very break goes: an empty line that is one of a run of empty
        // lines above it is a blank line of the code with others around it, and it is no more the
        // break of the page than the ones above it. Where the lines above it are empty as well, the
        // cut is where the page put it, and the empty lines at the end of the part above are the
        // empty paragraphs of the cell the trim takes off (see below).
        while (splitAt > 1 && isBlankText(lines.get(splitAt - 1).text())
                && !isBlankText(lines.get(splitAt - 2).text())) {
            splitAt--;
        }
        List<String> moved = new ArrayList<String>();
        for (int i = splitAt; i < lines.size(); i++) {
            moved.add(lines.get(i).text());
        }
        while (moved.size() > 1 && isBlankText(moved.get(moved.size() - 1))) {
            moved.remove(moved.size() - 1);
        }

        // Keep the source intact until the new part is available only when its producer exposes
        // Writer's whole-text copy API. Producers without it retain the original cut-before-insert
        // order and the batched-string fallback below.
        XText source = Listing.textOf(table);
        if (source == null) {
            source = lines.get(splitAt).range().getText();
        }
        boolean copyCandidate = UnoRuntime.queryInterface(XTextCopy.class, source) != null;
        if (!copyCandidate) {
            trimSplitSourceTail(source, table, lines, splitAt);
        }
        // The line above the part, and the part under it, in the order they stand in.
        //
        // Where the producer makes a cursor at the anchor of a table, the part goes directly below
        // the table that was cut, and the line is put above the part afterwards. Where it does not
        // — which is what Writer does, and what stopped the step on the user's document — the two
        // are written the other way round: the line goes into the paragraph below the table that
        // was cut, with the break in front of it, so it is a paragraph of its own between that
        // table and its text, and the part is then written at the start of the paragraph below the
        // line. A part written at the end of the line's own paragraph would land after every part
        // below it, and the parts would stand in the reverse of their order.
        boolean fallback = false;
        XTextCursor line = null;
        XTextTable made = null;

        fallback = anchoredPlace(doc, table) == null;
        if (fallback) {
            XTextCursor below = placeUnderTable(doc, table, elements, tableIndex);
            if (below != null) {
                line = insertAbove(doc, below, continuation(number), false);
            }
            if (line != null) {
                made = putTableAt(doc, underLine(line));
            }
        } else {
            made = putTableBelow(doc, table);
        }

        if (made == null) {
            return null; // a producer that makes no table here: the listing stays one table
        }
        boolean sourceTrimmed = !copyCandidate;

        boolean copied;

        XText target = Listing.textOf(made);
        copied = Listing.copyRemainderIntoFreshCell(source, target, lines, splitAt, moved);
        if (copied) {
        } else {
            if (copyCandidate && !sourceTrimmed) {
                trimSplitSourceTail(source, table, lines, splitAt);
                sourceTrimmed = true;
            }
            Listing.appendIntoFreshCell(target, moved);
        }

        // A part written into a cell made fresh — the producer that makes no cursor at the anchor
        // of a table — begins with the empty paragraph the cell must have, and that paragraph is
        // where the first line of the part goes (see Listing#append). Where the first line of the
        // part is code, the empty line the write may leave above it is the room of the cell and
        // goes. Where the first line of the part is itself empty, that empty paragraph *is* the
        // line, and taking it away would take a line out of the listing.
        if (fallback && !moved.isEmpty() && !isBlankText(moved.get(0))) {

            trimFreshCellStart(made);

        }

        // The copied tail is now safe in its new cell; for that path, remove it from the source
        // in one range edit and keep the page above exactly its original line count.
        if (!sourceTrimmed) {
            trimSplitSourceTail(source, table, lines, splitAt);
        }

        List<Paragraph> part =
                com.example.officeformatter.util.ListingTables.paragraphsOf(doc, made);
        // This is a fresh table containing only the moved listing paragraphs, whether copied
        // or rebuilt as text. The reset clears manual formatting from either path; setting the
        // known style directly avoids property reads for every paragraph.

        boolean assigned = false;
        try {
            assigned = setStyleOnTextRange(Listing.textOf(made), part,
                    StyleNames.PARA_LISTING);
        } catch (Exception rangeStyleUnavailable) {
            // Some producers do not apply paragraph properties to a multi-paragraph range.
        }
        if (!assigned) {
            for (Paragraph p : part) {
                p.setStyle(StyleNames.PARA_LISTING);
            }
        }

        resetDirectFormattingOnTextRange(Listing.textOf(made), part,
                DirectFormatting.LISTING);

        // A part is a page's worth of code by definition: the rest of a listing that the
        // break cut, and it must be allowed to be cut again where the next page ends.

        formTable(made, true);

        if (!fallback) {
            XTextCursor above = anchoredPlace(doc, made);
            line = above == null ? null : insertAbove(doc, above, continuation(number), false);
        }

        // The empty paragraph the cut left between the part above and this one is where the line
        // was written, and the line took its place: an empty line left between the line and the
        // part below it would be a paragraph of the text that says nothing, and the parts of the
        // listing would stand apart from the lines that announce them. The last paragraph of the
        // text stays — a text ends with one.

        removeEmptyAbove(doc, made);
        // The part begins a page, and it is the line above it that begins it: a page break is a
        // property of a paragraph of the text, and the line and the table below it stand on the
        // page together. A break on a line inside the cell of a table does nothing at all.
        setPageBreak(line);

        return line == null ? null : line.getStart();
    }

    /** Sets one paragraph style over a cell selection when the producer supports it. */
    private static boolean setStyleOnTextRange(XText text, List<Paragraph> paragraphs, String style)
            throws Exception {
        if (paragraphs.isEmpty()) {
            return true;
        }
        XTextCursor selection = text.createTextCursor();
        selection.gotoStart(false);
        selection.gotoEnd(true);
        XPropertySet properties = UnoRuntime.queryInterface(XPropertySet.class, selection);
        if (properties == null) {
            return false;
        }
        properties.setPropertyValue("ParaStyleName", style);
        // A fresh paragraph has the requested style name directly. If the producer styled only the
        // cursor's first paragraph, the caller falls back to setting each paragraph individually.
        return style.equals(paragraphs.get(0).styleName())
                && style.equals(paragraphs.get(paragraphs.size() - 1).styleName());
    }

    /** Resets a fresh split cell's direct formatting with one range-level property-state query. */
    private static void resetDirectFormattingOnTextRange(XText text, List<Paragraph> paragraphs,
            String... properties) throws Exception {
        if (paragraphs.isEmpty()) {
            return;
        }
        XTextCursor selection = text.createTextCursor();
        selection.gotoStart(false);
        selection.gotoEnd(true);
        XPropertyState state = UnoRuntime.queryInterface(XPropertyState.class, selection);
        if (state == null) {
            for (Paragraph paragraph : paragraphs) {
                paragraph.resetDirectFormatting(properties);
            }
            return;
        }
        com.sun.star.beans.PropertyState[] states;
        try {
            states = state.getPropertyStates(properties);
        } catch (Exception statesUnavailable) {
            states = null;
        }
        for (int i = 0; i < properties.length; i++) {
            if (states != null
                    && com.sun.star.beans.PropertyState.DEFAULT_VALUE.equals(states[i])) {
                continue;
            }
            try {
                state.setPropertyToDefault(properties[i]);
            } catch (Exception propertyUnavailable) {
                // a property the producer does not expose: nothing to reset
            }
        }
    }

    /**
     * Takes only the leading empty paragraphs off a fresh split cell. The caller has already
     * established that a nonblank moved line follows, so there is no need to enumerate the whole
     * cell and search for code as the general ListingTables.trimStart routine does.
     */
    private static void trimFreshCellStart(XTextTable table) throws Exception {
        XText text = Listing.textOf(table);
        if (text == null) {
            return;
        }
        for (int guard = 0; guard < 512; guard++) {
            XTextCursor first = text.createTextCursor();
            XParagraphCursor paragraph =
                    UnoRuntime.queryInterface(XParagraphCursor.class, first);
            if (paragraph == null || !paragraph.gotoStartOfParagraph(false)
                    || !paragraph.gotoEndOfParagraph(true)) {
                com.example.officeformatter.util.ListingTables.trimStart(table);
                return;
            }
            if (!isBlankText(first.getString())) {
                return;
            }
            first.collapseToEnd();
            if (!paragraph.gotoNextParagraph(false)) {
                com.example.officeformatter.util.ListingTables.trimStart(table);
                return;
            }
            first.goLeft((short) 1, true);
            first.setString("");
        }
    }

    /** Removes the moved tail from the source cell and leaves exactly the page's original lines. */
    private static void trimSplitSourceTail(XText source, XTextTable table,
            List<Paragraph> lines, int splitAt) throws Exception {

        XTextCursor tail = source.createTextCursorByRange(lines.get(splitAt).range().getStart());
        tail.gotoRange(source.getEnd(), true);
        tail.setString("");

        trimTo(table, splitAt);

    }

    /**
     * Takes the paragraphs off the end of a cell until it holds the number of lines it should.
     *
     * A paragraph goes with the break in front of it: its own text is what is left of the line above
     * it, and the line above becomes the last paragraph of the cell. Only the empty paragraphs the
     * clearing of the lines left behind are taken; the lines of the code, empty ones included, are
     * the lines of the page.
     */
    private static void trimTo(XTextTable table, int lines) throws Exception {
        for (int guard = 0; guard < 512; guard++) {
            List<Paragraph> held =
                    com.example.officeformatter.util.ListingTables.paragraphsOf(null, table);
            if (held.size() <= lines || held.isEmpty()) {
                return;
            }
            Paragraph last = held.get(held.size() - 1);
            XTextCursor cursor =
                    last.range().getText().createTextCursorByRange(last.range().getStart());
            cursor.collapseToStart();
            cursor.goLeft((short) 1, true);
            cursor.setString("");
        }
    }

    /**
     * Takes away the empty paragraph directly above a table, when something stands above that
     * paragraph: the line the cut left there, which the continuation took the place of. A table
     * that begins the text keeps the paragraph before it, as a text begins with one.
     */
    private static void removeEmptyAbove(XTextDocument doc, XTextTable table) throws Exception {
        List<Object> elements = topLevelElements(doc);
        for (int i = 1; i < elements.size(); i++) {
            Object found = UnoRuntime.queryInterface(XTextTable.class, elements.get(i));
            if (found == null || !UnoRuntime.areSame(found, table)) {
                continue;
            }
            Paragraph above = Paragraph.inCellOrNull(elements.get(i - 1), doc);
            if (above == null || !isBlank(above)) {
                return;     // the line stands there, or the text: nothing to take away
            }
            // The break in front of the empty paragraph is the one that goes: the empty line is
            // the end of the line above it, and the two become one paragraph — the line that
            // announces the part, standing directly above its table. Taking the empty paragraph out
            // with its own text takes the break after it, and with it the table the paragraph
            // carries; the break in front of it leaves the table where it stands, the empty line
            // being the last paragraph of the line above.
            XTextCursor cursor = above.range().getText().createTextCursorByRange(above.range());
            cursor.collapseToStart();
            cursor.goLeft((short) 1, true);         // the break in front of the empty line
            cursor.setString("");
            return;
        }
    }

    /** Makes the paragraph a cursor stands in begin a page, if there is one to make begin it. */
    private static void setPageBreak(XTextCursor line) throws Exception {
        if (line == null) {
            return;
        }
        XPropertySet paragraph = UnoRuntime.queryInterface(XPropertySet.class, line);
        if (paragraph != null) {
            paragraph.setPropertyValue("BreakType", BreakType.PAGE_BEFORE);
        }
    }

    /**
     * A table of one cell holding an empty paragraph, put into the text directly below the table
     * given: the place to write it at is the start of the paragraph that follows that table, which
     * is where Writer puts a table written there.
     */
    private static XTextTable putTableBelow(XTextDocument doc, XTextTable above) throws Exception {
        XTextRange after = rangeAfter(doc, above);
        if (after == null) {
            return null;
        }
        com.sun.star.lang.XMultiServiceFactory factory =
                UnoRuntime.queryInterface(com.sun.star.lang.XMultiServiceFactory.class, doc);
        if (factory == null) {
            return null;
        }
        Object made = factory.createInstance("com.sun.star.text.TextTable");
        XTextTable table = UnoRuntime.queryInterface(XTextTable.class, made);
        if (table == null) {
            return null;
        }
        table.initialize(1, 1);
        XText text = after.getText();
        XTextCursor at = text.createTextCursorByRange(after);
        at.collapseToStart();
        XTextContent content = UnoRuntime.queryInterface(XTextContent.class, table);
        text.insertTextContent(at, content, false);
        return table;
    }

    /**
     * The start of the text that follows a table: the paragraph below it, which the text of a
     * document always has — a table is never the last thing in a text, and two tables always have
     * a paragraph between them.
     */
    private static XTextRange rangeAfter(XTextDocument doc, XTextTable table) throws Exception {
        com.sun.star.container.XEnumerationAccess access =
                UnoRuntime.queryInterface(com.sun.star.container.XEnumerationAccess.class,
                        doc.getText());
        com.sun.star.container.XEnumeration enumeration = access.createEnumeration();
        boolean seen = false;
        while (enumeration.hasMoreElements()) {
            Object element = enumeration.nextElement();
            if (!seen) {
                Object found = UnoRuntime.queryInterface(XTextTable.class, element);
                if (found != null && UnoRuntime.areSame(found, table)) {
                    seen = true;
                }
                continue;
            }
            // Only a paragraph is the place to write at: a table is a range of the text too, and
            // the text that follows a table begins at the paragraph below it, not at the table
            // that may happen to stand there next.
            com.sun.star.lang.XServiceInfo info =
                    UnoRuntime.queryInterface(com.sun.star.lang.XServiceInfo.class, element);
            if (info == null || !info.supportsService("com.sun.star.text.Paragraph")) {
                continue;
            }
            XTextRange range = UnoRuntime.queryInterface(XTextRange.class, element);
            if (range != null) {
                return range.getStart();
            }
        }
        // The table was the last thing in the text: the end of the text is the place to write at.
        return doc.getText().getEnd();
    }

    /** True for a line of the code that holds nothing: spaces, tabs, non-breaking spaces. */
    private static boolean isBlankText(String line) {
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (!Character.isWhitespace(c) && c != '\u00A0' && c != '\u2007'
                    && c != '\u202F' && c != '\u200B' && c != '\uFEFF') {
                return false;
            }
        }
        return true;
    }

    /** Inserts a paragraph with the given text above the paragraph the position stands in. */
    private void insertAbove(XTextDocument doc, XTextRange place, String content) throws Exception {
        insertAbove(doc, textOfPlace(doc, place).createTextCursorByRange(place), content);
    }

    /**
     * The text a position of the document belongs to. The ranges that stand for a table — the
     * anchor a table hands out — answer no text of their own: Writer makes such a range from the
     * format of the table, and only a range that holds a place in the text has a text behind it.
     * The place the table hangs at is a place in the text of the document, so that is the text
     * that is written to.
     */
    private static XText textOfPlace(XTextDocument doc, XTextRange place) throws Exception {
        XText text = place == null ? null : place.getText();
        return text == null ? doc.getText() : text;
    }

}
