package com.example.officeformatter;

import com.example.officeformatter.util.TitlePage;
import com.example.officeformatter.util.Translations;
import com.sun.star.text.XTextDocument;
import com.sun.star.uno.XComponentContext;

/**
 * Shared UNO context and document state for a run. The document is null for steps that do not need one.
 */
public final class FormattingContext {

    private final XComponentContext unoContext;
    private final XTextDocument document;
    private final String language;
    private TitlePage titlePage;

    public FormattingContext(XComponentContext unoContext, XTextDocument document) {
        this.unoContext = unoContext;
        this.document = document;
        this.language = Translations.language(unoContext);
    }

    public String language() {
        return language;
    }

    public XComponentContext unoContext() {
        return unoContext;
    }

    /** Returns the active document, or null for a context-only step. */
    public XTextDocument document() {
        return document;
    }

    /** Where the title page ends. Computed on first use, then cached. */
    public TitlePage titlePage() throws Exception {
        if (titlePage == null) {
            titlePage = TitlePage.locate(document);
        }
        return titlePage;
    }
}
