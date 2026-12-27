package org.fogofwarlabs.sc4j.engine.client.text;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Holds how a {@link Font} lays out and places a line: the colour codes, the kerning switch, the canvas units per font unit and the
 * snapping of glyphs to whole pixels.
 * <p>
 * The pen of a styled line is in canvas units and moves by each advance times the scale. A style is immutable.
 */
public final class TextStyle {
    /**
     * The scale of text drawn one canvas unit per font unit.
     */
    public static final float UNIT_SCALE = 1;

    /**
     * The style of plain text: no colour codes, kerning on, one canvas unit per font unit, glyphs at their exact pen positions.
     */
    public static final @NotNull TextStyle DEFAULT = builder().build();

    /**
     * Builds {@link TextStyle} instances.
     */
    public static final class Builder {
        private @NotNull TextColorHook colors;
        private boolean kerning;
        private float scale;
        private boolean pixelSnapped;

        private Builder(@NotNull TextColorHook colors, boolean kerning, float scale, boolean pixelSnapped) {
            this.colors       = colors;
            this.kerning      = kerning;
            this.scale        = scale;
            this.pixelSnapped = pixelSnapped;
        }

        /**
         * Sets the colour codes of the text.
         *
         * @param colors the colour codes, or {@link TextColorHook#NONE}
         * @return this instance for chaining
         */
        public @NotNull Builder setColors(@NotNull TextColorHook colors) {
            this.colors = colors;

            return this;
        }

        /**
         * Sets whether the font adds its kerning between glyphs.
         *
         * @param kerning {@code true} to add the font's kerning, {@code false} otherwise
         * @return this instance for chaining
         */
        public @NotNull Builder setKerning(boolean kerning) {
            this.kerning = kerning;

            return this;
        }

        /**
         * Sets the canvas units per font unit, which multiply glyph offsets, sizes and advances.
         *
         * @param scale the scale, greater than {@code 0}
         * @return this instance for chaining
         */
        public @NotNull Builder setScale(float scale) {
            this.scale = scale;

            return this;
        }

        /**
         * Sets whether the font places the left and top edges of each glyph on whole pixels. The font decides how it rounds.
         * <p>
         * The pen keeps its exact position.
         *
         * @param pixelSnapped {@code true} to place glyphs on whole pixels, {@code false} otherwise
         * @return this instance for chaining
         */
        public @NotNull Builder setPixelSnapped(boolean pixelSnapped) {
            this.pixelSnapped = pixelSnapped;

            return this;
        }

        /**
         * Builds a {@link TextStyle} instance from the builder's values.
         *
         * @return the built {@link TextStyle} instance
         * @throws IllegalArgumentException if the scale is not greater than {@code 0}
         */
        public @NotNull TextStyle build() {
            if (!(this.scale > 0)) {
                throw Exceptions.newIllegalArgumentException("Invalid text scale {0}", this.scale);
            }

            return new TextStyle(this);
        }
    }

    /**
     * Creates a {@link Builder} instance with the values of {@link #DEFAULT}.
     *
     * @return the created {@link Builder} instance
     */
    public static @NotNull Builder builder() {
        return new Builder(TextColorHook.NONE, true, UNIT_SCALE, false);
    }

    /**
     * Creates a {@link Builder} instance with the values of a style.
     *
     * @param style the style whose values the builder starts with
     * @return the created {@link Builder} instance
     */
    public static @NotNull Builder builder(@NotNull TextStyle style) {
        return new Builder(style.colors, style.kerning, style.scale, style.pixelSnapped);
    }


    private final @NotNull TextColorHook colors;
    private final boolean kerning;
    private final float scale;
    private final boolean pixelSnapped;

    private TextStyle(@NotNull Builder builder) {
        this.colors       = builder.colors;
        this.kerning      = builder.kerning;
        this.scale        = builder.scale;
        this.pixelSnapped = builder.pixelSnapped;
    }

    /**
     * @return the colour codes of the text
     */
    public @NotNull TextColorHook getColors() {
        return this.colors;
    }

    /**
     * @return {@code true} if the font adds its kerning between glyphs, {@code false} otherwise
     */
    public boolean isKerning() {
        return this.kerning;
    }

    /**
     * @return the canvas units per font unit
     */
    public float getScale() {
        return this.scale;
    }

    /**
     * @return {@code true} if the left and top edges of each glyph are placed on whole pixels, {@code false} if at its exact pen position
     */
    public boolean isPixelSnapped() {
        return this.pixelSnapped;
    }
}
