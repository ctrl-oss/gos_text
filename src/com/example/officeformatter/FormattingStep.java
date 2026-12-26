package com.example.officeformatter;

/**
 * One self-contained formatting step. Steps are numbered after the points of
 * the formatting requirements and are run by {@link DocumentFormatter},
 * either all together or one at a time from the menu.
 *
 * Steps must be idempotent: running a step twice gives the same result as once.
 */
public interface FormattingStep {

    /** Catalog key for the human-readable step title. */
    String titleKey();

    /** English fallback for callers without a formatting context. */
    default String title() {
        return com.example.officeformatter.util.Translations.text("en", titleKey());
    }

    /** Localized title for the active LibreOffice UI language. */
    default String title(FormattingContext context) {
        return com.example.officeformatter.util.Translations.text(context.language(), titleKey());
    }

    void apply(FormattingContext ctx) throws Exception;

    /** Whether the dispatcher must find an active Writer document before running this step. */
    default boolean requiresDocument() {
        return true;
    }

    /** Whether the step displays its own result instead of the dispatcher's generic success message. */
    default boolean providesFeedback() {
        return false;
    }
}
