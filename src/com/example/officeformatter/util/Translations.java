package com.example.officeformatter.util;

import com.example.officeformatter.FormattingContext;
import com.sun.star.beans.PropertyValue;
import com.sun.star.container.XNameAccess;
import com.sun.star.lang.XMultiComponentFactory;
import com.sun.star.lang.XMultiServiceFactory;
import com.sun.star.uno.UnoRuntime;
import com.sun.star.uno.XComponentContext;

import java.io.IOException;
import java.io.InputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.Properties;

/** Loads the shared English and Russian translation catalog. */
public final class Translations {

    private static final Properties CATALOG = loadCatalog();

    private Translations() {
    }

    public static String language(XComponentContext context) {
        String configured = libreOfficeLanguage(context);
        if (isSupported(configured)) {
            return configured;
        }
        String system = Locale.getDefault().getLanguage().toLowerCase(Locale.ROOT);
        return isSupported(system) ? system : "en";
    }

    public static String text(FormattingContext context, String key) {
        return text(context == null ? language(null) : context.language(), key);
    }

    public static String text(XComponentContext context, String key) {
        return text(language(context), key);
    }

    public static String text(String language, String key) {
        String value = CATALOG.getProperty(key + "." + normalize(language));
        if (value == null) {
            value = CATALOG.getProperty(key + ".en");
        }
        if (value == null) {
            throw new IllegalArgumentException("Missing translation: " + key);
        }
        return value.replace("\\n", "\n");
    }

    public static String format(FormattingContext context, String key, Object... arguments) {
        return format(context == null ? language(null) : context.language(), key, arguments);
    }

    public static String format(String language, String key, Object... arguments) {
        return new MessageFormat(text(language, key), new Locale(normalize(language)))
                .format(arguments);
    }

    private static String libreOfficeLanguage(XComponentContext context) {
        if (context == null) {
            return null;
        }
        try {
            XMultiComponentFactory services = context.getServiceManager();
            Object provider = services.createInstanceWithContext(
                    "com.sun.star.configuration.ConfigurationProvider", context);
            XMultiServiceFactory providerFactory = UnoRuntime.queryInterface(
                    XMultiServiceFactory.class, provider);
            if (providerFactory == null) {
                return null;
            }
            PropertyValue nodePath = new PropertyValue();
            nodePath.Name = "nodepath";
            nodePath.Value = "/org.openoffice.Setup/L10N";
            Object access = providerFactory.createInstanceWithArguments(
                    "com.sun.star.configuration.ConfigurationAccess", new Object[] { nodePath });
            XNameAccess settings = UnoRuntime.queryInterface(XNameAccess.class, access);
            if (settings == null) {
                return null;
            }
            String locale = String.valueOf(settings.getByName("ooLocale")).replace('_', '-');
            int regionSeparator = locale.indexOf('-');
            String language = regionSeparator < 0 ? locale : locale.substring(0, regionSeparator);
            return normalize(language);
        } catch (Exception unavailable) {
            return null;
        }
    }

    private static boolean isSupported(String language) {
        return language != null && CATALOG.containsKey("message.done." + normalize(language));
    }

    private static String normalize(String language) {
        return language == null ? "" : language.toLowerCase(Locale.ROOT);
    }

    private static Properties loadCatalog() {
        Properties catalog = new Properties();
        try (InputStream input = Translations.class.getResourceAsStream(
                "/com/example/officeformatter/util/translations.properties")) {
            if (input == null) {
                throw new IOException("translations.properties is missing from the extension");
            }
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(input, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) {
                    continue;
                }
                int separator = trimmed.indexOf('=');
                if (separator < 1) {
                    throw new IOException("Invalid translation entry: " + trimmed);
                }
                catalog.setProperty(trimmed.substring(0, separator).trim(),
                        trimmed.substring(separator + 1).trim());
            }
            return catalog;
        } catch (IOException e) {
            throw new IllegalStateException("Unable to load translations.properties", e);
        }
    }
}
