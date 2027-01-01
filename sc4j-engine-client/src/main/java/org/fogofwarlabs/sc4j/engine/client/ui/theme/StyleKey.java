package org.fogofwarlabs.sc4j.engine.client.ui.theme;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names a style of a {@link Theme}, such as a colour, a size, a font, a box or a {@link WidgetSkin}, with the value of a theme that sets none.
 * Keys compare by identity.
 *
 * @param <T> the class of the style value
 */
public final class StyleKey<T> {
    /**
     * Creates a {@link StyleKey} instance with a default value.
     *
     * @param <T>          the class of the style value
     * @param name         the key name, for diagnostics
     * @param defaultValue the value of a theme that sets none, or {@code null} for none
     * @return the created {@link StyleKey} instance
     */
    public static <T> @NotNull StyleKey<T> of(@NotNull String name, @Nullable T defaultValue) {
        return new StyleKey<>(name, defaultValue);
    }


    private final @NotNull String name;
    private final @Nullable T defaultValue;

    private StyleKey(@NotNull String name, @Nullable T defaultValue) {
        this.name         = name;
        this.defaultValue = defaultValue;
    }

    /**
     * @return the key name, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the value of a theme that sets none, or {@code null} for none
     */
    public @Nullable T findDefaultValue() {
        return this.defaultValue;
    }

    /**
     * @return the key name
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
