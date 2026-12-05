package org.fogofwarlabs.sc4j.engine.client.ui.theme;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Holds the look of the interface as style values by {@link StyleKey}: colours, sizes, the font, boxes and the {@link WidgetSkin} of each
 * widget class. A key the theme sets nothing for gives its default value, the engine's plain look; a game restyles every widget by setting
 * the keys it changes, without subclassing widgets. Themes are immutable; {@link #toBuilder} derives another one.
 */
public final class Theme {
    /**
     * The theme without style values: every key gives its default value.
     */
    public static final @NotNull Theme EMPTY = new Theme(Map.of());

    /**
     * Builds {@link Theme} instances.
     */
    public static final class Builder {
        private final @NotNull Map<@NotNull StyleKey<?>, @NotNull Object> styles;

        private Builder(@NotNull Map<@NotNull StyleKey<?>, @NotNull Object> styles) {
            this.styles = new HashMap<>(styles);
        }

        /**
         * Sets the value of a style.
         *
         * @param <T>   the class of the style value
         * @param key   the style
         * @param value the value
         * @return this instance for chaining
         */
        public <T> @NotNull Builder set(@NotNull StyleKey<T> key, @NotNull T value) {
            this.styles.put(key, value);

            return this;
        }

        /**
         * Drops the value of a style, so the key's default value applies again.
         *
         * @param key the style
         * @return this instance for chaining
         */
        public @NotNull Builder clear(@NotNull StyleKey<?> key) {
            this.styles.remove(key);

            return this;
        }

        /**
         * Builds a {@link Theme} instance from the builder's values.
         *
         * @return the built {@link Theme} instance
         */
        public @NotNull Theme build() {
            return new Theme(Map.copyOf(this.styles));
        }
    }

    /**
     * Creates a {@link Builder} instance without style values.
     *
     * @return the created {@link Builder} instance
     */
    public static @NotNull Builder builder() {
        return new Builder(Map.of());
    }


    private final @NotNull Map<@NotNull StyleKey<?>, @NotNull Object> styles;

    private Theme(@NotNull Map<@NotNull StyleKey<?>, @NotNull Object> styles) {
        this.styles = styles;
    }

    /**
     * Finds the value of a style.
     *
     * @param <T> the class of the style value
     * @param key the style
     * @return the theme's value, else the key's default value, or {@code null} if neither exists
     */
    @SuppressWarnings("unchecked")
    public <T> @Nullable T find(@NotNull StyleKey<T> key) {
        Object value = this.styles.get(key);

        return value != null ? (T) value : key.getDefaultValue();
    }

    /**
     * Returns the value of a style that the theme or the key's default gives.
     *
     * @param <T> the class of the style value
     * @param key the style
     * @return the theme's value, else the key's default value
     * @throws IllegalStateException if the theme sets no value and the key has no default value
     */
    public <T> @NotNull T get(@NotNull StyleKey<T> key) {
        T value = this.find(key);

        if (value == null) {
            throw Exceptions.newIllegalStateException("The theme has no value for the style {0}.", key);
        }

        return value;
    }

    /**
     * Returns a colour style.
     *
     * @param key the colour style
     * @return the packed {@code 0xRRGGBBAA} colour
     * @throws IllegalStateException if the theme sets no value and the key has no default value
     */
    public int getColor(@NotNull StyleKey<Integer> key) {
        return this.get(key);
    }

    /**
     * Returns a size style.
     *
     * @param key the size style
     * @return the size in logical units
     * @throws IllegalStateException if the theme sets no value and the key has no default value
     */
    public float getSize(@NotNull StyleKey<Float> key) {
        return this.get(key);
    }


    /**
     * Creates a {@link Builder} instance that starts with this theme's values, to derive another theme.
     *
     * @return the created {@link Builder} instance
     */
    public @NotNull Builder toBuilder() {
        return new Builder(this.styles);
    }
}
