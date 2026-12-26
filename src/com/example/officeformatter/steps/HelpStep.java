package com.example.officeformatter.steps;

import com.example.officeformatter.FormattingContext;
import com.example.officeformatter.FormattingStep;
import com.example.officeformatter.util.MessageBoxes;
import com.example.officeformatter.util.Translations;

/** Displays usage guidance without requiring an open Writer document. */
public final class HelpStep implements FormattingStep {

    @Override
    public String titleKey() {
        return "step.help";
    }

    @Override
    public void apply(FormattingContext ctx) {
        MessageBoxes.showInfo(ctx.unoContext(),
                Translations.text(ctx.language(), "message.windowTitle"),
                Translations.text(ctx.language(), "help.body"));
    }

    @Override
    public boolean requiresDocument() {
        return false;
    }

    @Override
    public boolean providesFeedback() {
        return true;
    }

}
