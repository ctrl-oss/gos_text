package com.example.officeformatter.util;

import com.sun.star.awt.MessageBoxButtons;
import com.sun.star.awt.MessageBoxType;
import com.sun.star.awt.XMessageBox;
import com.sun.star.awt.XMessageBoxFactory;
import com.sun.star.lang.XMultiComponentFactory;
import com.sun.star.uno.UnoRuntime;
import com.sun.star.uno.XComponentContext;

/** Shows informational messages through LibreOffice's UI toolkit. */
public final class MessageBoxes {

    private MessageBoxes() {
    }

    public static void showInfo(XComponentContext context, String title, String text) {
        try {
            XMultiComponentFactory services = context.getServiceManager();
            Object toolkit = services.createInstanceWithContext("com.sun.star.awt.Toolkit", context);
            XMessageBoxFactory factory = UnoRuntime.queryInterface(XMessageBoxFactory.class, toolkit);
            if (factory == null) {
                return;
            }
            XMessageBox box = factory.createMessageBox(null, MessageBoxType.INFOBOX,
                    MessageBoxButtons.BUTTONS_OK, title, text);
            if (box != null) {
                box.execute();
            }
        } catch (Exception ignored) {
            // A missing UI must not interrupt formatting.
        }
    }
}
