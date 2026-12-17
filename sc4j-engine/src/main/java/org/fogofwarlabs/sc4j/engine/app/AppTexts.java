package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.text.TextCatalog;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.MissingResourceException;

/**
 * Holds the texts of the engine's application scenes ({@link AppText}) of one locale, read from the application catalog once on creation;
 * reading a text allocates nothing. The locale is the run's ({@link ModContext#getLocale()}). A language the
 * catalog does not have reads the English texts.
 */
public final class AppTexts {
    private static final @NotNull TextCatalog CATALOG = new TextCatalog("org.fogofwarlabs.sc4j.engine.app.app", AppTexts.class.getClassLoader());

    private final @NotNull Locale locale;
    private final @NotNull String @NotNull [] texts;

    /**
     * Creates an {@link AppTexts} instance with the texts of a locale.
     *
     * @param locale the locale of the texts
     * @throws MissingResourceException if the catalog lacks a text
     */
    public AppTexts(@NotNull Locale locale) {
        AppText[] keys = AppText.values();

        this.locale = locale;
        this.texts  = new String[keys.length];

        for (AppText key : keys) {
            this.texts[key.ordinal()] = CATALOG.get(key, locale);
        }
    }

    /**
     * @return the locale of the texts
     */
    public @NotNull Locale getLocale() {
        return this.locale;
    }


    /**
     * Returns a text.
     *
     * @param text the text's key
     * @return the text of the locale's language, the English text for a language the catalog does not have
     */
    public @NotNull String get(@NotNull AppText text) {
        return this.texts[text.ordinal()];
    }

    /**
     * Returns a text with its values.
     *
     * @param text   the text's key
     * @param values the values of the text's {@code {0}}, {@code {1}}, ... placeholders in order
     * @return the formatted text
     */
    public @NotNull String format(@NotNull AppText text, @NotNull Object @NotNull ... values) {
        return Exceptions.format(this.get(text), values);
    }
}
