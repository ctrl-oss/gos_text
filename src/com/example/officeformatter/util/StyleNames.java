package com.example.officeformatter.util;

/**
 * Programmatic (locale-independent) style names. The UI shows translated
 * names, but the UNO API always uses these.
 */
public final class StyleNames {

    public static final String PAGE_MAIN = "Standard";
    public static final String PAGE_FIRST = "First Page";

    /** "Default Paragraph Style" in the UI. */
    public static final String PARA_DEFAULT = "Standard";
    /** "Body Text" in the UI: the style that carries the main-text formatting. */
    public static final String PARA_BODY = "Text body";
    public static final String[] HEADINGS = { "Heading 1", "Heading 2", "Heading 3" };
    /** Custom style created by StructuralHeadingsStep. */
    public static final String PARA_STRUCTURAL = "Структурный заголовок";
    /** Custom style created by AppendicesStep: the title under "ПРИЛОЖЕНИЕ А". */
    public static final String PARA_APPENDIX_TITLE = "Заголовок приложения";

    /**
     * Custom style created by ContentsStep for the heading СОДЕРЖАНИЕ: looks like the other structural
     * headings, but has outline level 0 so that the table of contents does not list itself.
     */
    public static final String PARA_CONTENTS_HEADING = "Заголовок содержания";
    /** LibreOffice's own style for figure captions ("Illustration"), formatted by FiguresStep. */
    public static final String PARA_FIGURE_CAPTION = "Illustration";
    /** Custom character style made by FiguresStep: marks a reference to a figure in the text. */
    public static final String CHAR_FIGURE_REFERENCE = "Ссылка на рисунок";

    /** Custom style created by ListingsStep: the lines of a listing (program code). */
    public static final String PARA_LISTING = "Листинг";
    /** Custom style created by ListingsStep: the title of a listing ("Листинг N — Наименование"). */
    public static final String PARA_LISTING_TITLE = "Название листинга";
    /** Custom character style made by ListingsStep: marks a reference to a listing in the text. */
    public static final String CHAR_LISTING_REFERENCE = "Ссылка на листинг";

    /** Custom list style created by SourcesStep for the list of references ("1.", "2." ...). */
    public static final String LIST_SOURCES = "Список источников";
    /**
     * Custom list style created by ListsStep for new lists: the GOST hierarchy "—", "а)", "1)"
     * on levels 1, 2, 3 (then repeating). Apply it from the Styles sidebar (List Styles).
     */
    public static final String LIST_GOST = "Перечисление ГОСТ";
    /** The list style behind chapter numbering. */
    public static final String LIST_OUTLINE = "Outline";

    private StyleNames() {
    }

    /** Styles in which ordinary running text is found. */
    public static boolean isBodyStyle(String name) {
        return PARA_DEFAULT.equals(name) || PARA_BODY.equals(name);
    }

    /** "Heading 1", "Heading 2" ... of any level, and the styles made by StructuralHeadingsStep and AppendicesStep. */
    public static boolean isHeadingLike(String name) {
        return name != null && (name.startsWith("Heading") || PARA_STRUCTURAL.equals(name)
                || PARA_CONTENTS_HEADING.equals(name) || PARA_APPENDIX_TITLE.equals(name));
    }

    public static boolean isHeadingStyle(String name) {
        for (String h : HEADINGS) {
            if (h.equals(name)) {
                return true;
            }
        }
        return false;
    }
}
