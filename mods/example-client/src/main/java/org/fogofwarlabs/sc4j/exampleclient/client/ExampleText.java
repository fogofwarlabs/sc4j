package org.fogofwarlabs.sc4j.exampleclient.client;

import org.fogofwarlabs.sc4j.base.text.TextCatalog;
import org.fogofwarlabs.sc4j.base.text.TranslatedText;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Names the texts of the example's own scenes by their text key. The texts are in the catalog of this package ({@code texts.properties} in
 * English, one file per other language); a text with {@code {0}} takes its value ({@link #format}). The engine's scenes keep their own texts.
 */
public enum ExampleText implements TranslatedText {
    /**
     * The label of the button that watches a computer game.
     */
    WATCH,
    /**
     * The line under the title: what the watched games are.
     */
    COMPUTER_GAME,
    /**
     * The outcome of a watched game with a winner: {@code {0} wins}, the winner's name.
     */
    WINNER;

    private static final @NotNull TextCatalog CATALOG = new TextCatalog("org.fogofwarlabs.sc4j.exampleclient.client.texts",
                                                                        ExampleText.class.getClassLoader());

    private static final @NotNull String KEY_PREFIX = "example.";


    private final @NotNull String translationKey;

    ExampleText() {
        this.translationKey = KEY_PREFIX + this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * @return the key of the text in the catalog, {@code example.} and the lowercase name
     */
    @Override
    public @NotNull String getTranslationKey() {
        return this.translationKey;
    }


    /**
     * Returns the text in a locale.
     *
     * @param locale the locale
     * @return the text of the locale's language, the English text for a language the catalog does not have
     */
    public @NotNull String get(@NotNull Locale locale) {
        return CATALOG.get(this, locale);
    }

    /**
     * Returns the text in a locale with its values.
     *
     * @param locale the locale
     * @param values the values of the text's placeholders in order
     * @return the formatted text
     */
    public @NotNull String format(@NotNull Locale locale, @NotNull Object @NotNull ... values) {
        return CATALOG.format(this, locale, values);
    }
}
