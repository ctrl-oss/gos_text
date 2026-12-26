package com.example.officeformatter.util;

import com.sun.star.beans.XPropertySet;
import com.sun.star.container.XNameAccess;
import com.sun.star.container.XNameContainer;
import com.sun.star.lang.XMultiServiceFactory;
import com.sun.star.style.XStyle;
import com.sun.star.style.XStyleFamiliesSupplier;
import com.sun.star.text.XTextDocument;
import com.sun.star.uno.UnoRuntime;

/** Access to the document's style families. */
public final class Styles {

    private Styles() {
    }

    public static XNameContainer family(XTextDocument doc, String familyName) throws Exception {
        XStyleFamiliesSupplier supplier = UnoRuntime.queryInterface(XStyleFamiliesSupplier.class, doc);
        XNameAccess families = supplier.getStyleFamilies();
        return UnoRuntime.queryInterface(XNameContainer.class, families.getByName(familyName));
    }

    private static XPropertySet get(XTextDocument doc, String familyName, String styleName) throws Exception {
        XNameContainer family = family(doc, familyName);
        if (!family.hasByName(styleName)) {
            throw new IllegalStateException(
                    "Style \"" + styleName + "\" not found in family " + familyName + ".");
        }
        return UnoRuntime.queryInterface(XPropertySet.class, family.getByName(styleName));
    }

    public static XPropertySet pageStyle(XTextDocument doc, String name) throws Exception {
        return get(doc, "PageStyles", name);
    }

    public static XPropertySet paragraphStyle(XTextDocument doc, String name) throws Exception {
        return get(doc, "ParagraphStyles", name);
    }

    public static XPropertySet numberingStyle(XTextDocument doc, String name) throws Exception {
        return get(doc, "NumberingStyles", name);
    }

    /** Returns the character style, creating it if it does not exist yet. */
    public static XPropertySet getOrCreateCharacterStyle(XTextDocument doc, String name) throws Exception {
        XNameContainer styles = family(doc, "CharacterStyles");
        if (!styles.hasByName(name)) {
            XMultiServiceFactory factory = UnoRuntime.queryInterface(XMultiServiceFactory.class, doc);
            styles.insertByName(name, factory.createInstance("com.sun.star.style.CharacterStyle"));
        }
        return UnoRuntime.queryInterface(XPropertySet.class, styles.getByName(name));
    }

    /** Returns the list style, creating an empty one if it does not exist yet. */
    public static XPropertySet getOrCreateNumberingStyle(XTextDocument doc, String name) throws Exception {
        XNameContainer styles = family(doc, "NumberingStyles");
        if (!styles.hasByName(name)) {
            XMultiServiceFactory factory = UnoRuntime.queryInterface(XMultiServiceFactory.class, doc);
            styles.insertByName(name, factory.createInstance("com.sun.star.style.NumberingStyle"));
        }
        return UnoRuntime.queryInterface(XPropertySet.class, styles.getByName(name));
    }

    /** Returns the paragraph style, creating it (based on {@code parent}) if it does not exist yet. */
    public static XPropertySet getOrCreateParagraphStyle(XTextDocument doc, String name, String parent)
            throws Exception {
        XNameContainer styles = family(doc, "ParagraphStyles");
        if (!styles.hasByName(name)) {
            XMultiServiceFactory factory = UnoRuntime.queryInterface(XMultiServiceFactory.class, doc);
            styles.insertByName(name, factory.createInstance("com.sun.star.style.ParagraphStyle"));
            // The parent is set through XStyle; "ParentStyle" is not a settable property.
            XStyle created = UnoRuntime.queryInterface(XStyle.class, styles.getByName(name));
            created.setParentStyle(parent);
        }
        return UnoRuntime.queryInterface(XPropertySet.class, styles.getByName(name));
    }
}
