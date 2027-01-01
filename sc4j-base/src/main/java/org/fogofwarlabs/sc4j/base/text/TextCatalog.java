package org.fogofwarlabs.sc4j.base.text;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.ResourceBundle.Control;

/**
 * Reads the texts of one catalog: a properties resource bundle with one file per language ({@code <name>.properties} in English,
 * {@code <name>_ko.properties}, ...), UTF-8, whose texts take their values in {@code {0}}, {@code {1}}, ... placeholders. A language the
 * catalog does not have reads the English file, never the default locale's.
 */
public final class TextCatalog {
    private static final @NotNull Control NO_FALLBACK = Control.getNoFallbackControl(Control.FORMAT_PROPERTIES);

    private final @NotNull String bundleName;
    private final @NotNull ClassLoader classLoader;

    /**
     * Creates a {@link TextCatalog} instance.
     *
     * @param bundleName  the base name of the bundle, such as {@code org.fogofwarlabs.sc4j.net.discovery.net}
     * @param classLoader the class loader of the bundle's files, the one of the module that holds them
     */
    public TextCatalog(@NotNull String bundleName, @NotNull ClassLoader classLoader) {
        this.bundleName  = bundleName;
        this.classLoader = classLoader;
    }

    /**
     * Returns the text of a key in a locale.
     *
     * @param key    the key of the text
     * @param locale the locale of the text
     * @return the text of the locale's language, the English text for a language the catalog does not have
     * @throws MissingResourceException if the catalog lacks the text
     */
    public @NotNull String get(@NotNull String key, @NotNull Locale locale) {
        return ResourceBundle.getBundle(this.bundleName, locale, this.classLoader, NO_FALLBACK).getString(key);
    }

    /**
     * Finds the text of a key in a locale, for texts that only some keys have.
     *
     * @param key    the key of the text
     * @param locale the locale of the text
     * @return the text of the locale's language, the English text for a language the catalog does not have, or {@code null} if the catalog lacks it
     */
    public @Nullable String find(@NotNull String key, @NotNull Locale locale) {
        ResourceBundle bundle = ResourceBundle.getBundle(this.bundleName, locale, this.classLoader, NO_FALLBACK);

        return bundle.containsKey(key) ? bundle.getString(key) : null;
    }

    /**
     * Returns the text of a translated text in a locale.
     *
     * @param text   the text
     * @param locale the locale of the text
     * @return the text of the locale's language, the English text for a language the catalog does not have
     * @throws MissingResourceException if the catalog lacks the text
     */
    public @NotNull String get(@NotNull TranslatedText text, @NotNull Locale locale) {
        return this.get(text.getTranslationKey(), locale);
    }

    /**
     * Returns the text of a key in a locale with its values.
     *
     * @param key    the key of the text
     * @param locale the locale of the text
     * @param values the values of the text's placeholders in order
     * @return the formatted text
     * @throws MissingResourceException if the catalog lacks the text
     */
    public @NotNull String format(@NotNull String key, @NotNull Locale locale, @Nullable Object @NotNull ... values) {
        return Exceptions.format(this.get(key, locale), values);
    }

    /**
     * Returns the text of a translated text in a locale with its values.
     *
     * @param text   the text
     * @param locale the locale of the text
     * @param values the values of the text's placeholders in order
     * @return the formatted text
     * @throws MissingResourceException if the catalog lacks the text
     */
    public @NotNull String format(@NotNull TranslatedText text, @NotNull Locale locale, @Nullable Object @NotNull ... values) {
        return this.format(text.getTranslationKey(), locale, values);
    }
}
