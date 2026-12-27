package org.fogofwarlabs.sc4j.engine.client.hud;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Keeps one formatted HUD text a widget shows every frame and formats it again only when its values or the locale of the texts change.
 */
final class ShownText {
    private final @NotNull HudTexts texts;
    private final @NotNull HudText key;

    private @Nullable Locale shownLocale;
    private @Nullable String shownName;
    private int shownFirst;
    private int shownSecond;
    private @Nullable String text;

    /**
     * Creates a {@link ShownText} instance that shows nothing yet.
     *
     * @param texts the engine HUD texts
     * @param key   the text's key
     */
    ShownText(@NotNull HudTexts texts, @NotNull HudText key) {
        this.texts = texts;
        this.key   = key;

        this.shownLocale = null;
        this.shownName   = null;
        this.shownFirst  = 0;
        this.shownSecond = 0;
        this.text        = null;
    }


    /**
     * Returns the text of one value, {@code {0}} the value.
     *
     * @param value the value
     * @return the text
     */
    @NotNull String format(int value) {
        String shown = this.text;

        if (shown != null && this.isShown(null, value, 0)) {
            return shown;
        }

        return this.remember(null, value, 0, this.texts.format(this.key, value));
    }

    /**
     * Returns the text of two values, {@code {0}} the first and {@code {1}} the second.
     *
     * @param first  the first value
     * @param second the second value
     * @return the text
     */
    @NotNull String format(int first, int second) {
        String shown = this.text;

        if (shown != null && this.isShown(null, first, second)) {
            return shown;
        }

        return this.remember(null, first, second, this.texts.format(this.key, first, second));
    }

    /**
     * Returns the text of a name and a value, {@code {0}} the name and {@code {1}} the value.
     *
     * @param name  the name
     * @param value the value
     * @return the text
     */
    @NotNull String formatNameFirst(@NotNull String name, int value) {
        String shown = this.text;

        if (shown != null && this.isShown(name, value, 0)) {
            return shown;
        }

        return this.remember(name, value, 0, this.texts.format(this.key, name, value));
    }

    /**
     * Returns the text of a value and a name, {@code {0}} the value and {@code {1}} the name.
     *
     * @param value the value
     * @param name  the name
     * @return the text
     */
    @NotNull String formatValueFirst(int value, @NotNull String name) {
        String shown = this.text;

        if (shown != null && this.isShown(name, value, 0)) {
            return shown;
        }

        return this.remember(name, value, 0, this.texts.format(this.key, value, name));
    }

    private boolean isShown(@Nullable String name, int first, int second) {
        String current = this.shownName;
        boolean sameName = current == null ? name == null : current.equals(name);

        return this.shownLocale == this.texts.getLocale() && sameName && this.shownFirst == first && this.shownSecond == second;
    }

    private @NotNull String remember(@Nullable String name, int first, int second, @NotNull String formatted) {
        this.shownLocale = this.texts.getLocale();
        this.shownName   = name;
        this.shownFirst  = first;
        this.shownSecond = second;
        this.text        = formatted;

        return formatted;
    }
}
