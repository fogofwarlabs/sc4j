package org.fogofwarlabs.sc4j.base.text;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.function.Supplier;

/**
 * Holds the texts of one enum in the current language, read from its {@link TextCatalog}. The language is the one a supplier gives, such as
 * {@code context::getLocale}: the first read after it changed reads the texts of the new language; any other read allocates nothing. A language the
 * catalog does not have reads the English texts.
 * <p>
 * Used by one thread.
 *
 * @param <T> the enum of the texts
 */
public final class TextTable<T extends Enum<T> & TranslatedText> {
    private final @NotNull TextCatalog catalog;
    private final @NotNull T @NotNull [] keys;
    private final @NotNull Supplier<@NotNull Locale> locales;

    private @NotNull Locale locale;
    private @NotNull String @NotNull [] texts;

    /**
     * Creates a {@link TextTable} instance and reads its texts.
     *
     * @param catalog the catalog
     * @param type    the enum of the texts
     * @param locales gives the current language
     * @throws MissingResourceException if the catalog lacks a text of the enum
     */
    public TextTable(@NotNull TextCatalog catalog, @NotNull Class<T> type, @NotNull Supplier<@NotNull Locale> locales) {
        this.catalog = catalog;
        this.keys    = type.getEnumConstants();
        this.locales = locales;

        this.locale = locales.get();
        this.texts  = this.readTexts(this.locale);
    }

    /**
     * Creates a {@link TextTable} instance of one language.
     *
     * @param catalog the catalog
     * @param type    the enum of the texts
     * @param locale  the language
     * @throws MissingResourceException if the catalog lacks a text of the enum
     */
    public TextTable(@NotNull TextCatalog catalog, @NotNull Class<T> type, @NotNull Locale locale) {
        this(catalog, type, () -> locale);
    }

    /**
     * @return the catalog of the texts
     */
    public @NotNull TextCatalog getCatalog() {
        return this.catalog;
    }

    /**
     * @return the current language
     */
    public @NotNull Locale getLocale() {
        return this.locales.get();
    }


    /**
     * Returns a text.
     *
     * @param text the text
     * @return the text in the current language
     * @throws MissingResourceException if the catalog lacks a text of a changed language
     */
    public @NotNull String get(@NotNull T text) {
        Locale current = this.locales.get();

        if (!current.equals(this.locale)) {
            this.texts  = this.readTexts(current);
            this.locale = current;
        }

        return this.texts[text.ordinal()];
    }

    /**
     * Returns a text with its values.
     *
     * @param text   the text
     * @param values the values of the text's {@code {0}}, {@code {1}}, ... placeholders in order
     * @return the filled text in the current language
     */
    public @NotNull String format(@NotNull T text, @NotNull Object @NotNull ... values) {
        return Exceptions.format(this.get(text), values);
    }

    /**
     * Returns several texts, such as the headers of a table.
     *
     * @param texts the texts
     * @return the texts in the current language, in the same order
     */
    public @NotNull List<@NotNull String> getAll(@NotNull List<@NotNull T> texts) {
        List<String> shown = new ArrayList<>(texts.size());

        for (T text : texts) {
            shown.add(this.get(text));
        }

        return shown;
    }

    private @NotNull String @NotNull [] readTexts(@NotNull Locale current) {
        String[] read = new String[this.keys.length];

        for (T key : this.keys) {
            read[key.ordinal()] = this.catalog.get(key, current);
        }

        return read;
    }
}
