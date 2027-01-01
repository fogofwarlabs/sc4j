package org.fogofwarlabs.sc4j.engine.client.text;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.jetbrains.annotations.NotNull;

/**
 * Measures every character with one width and draws nothing.
 */
public final class FixedFontFixture implements Font {
    private final float characterWidth;
    private final int lineHeight;

    /**
     * Creates a {@link FixedFontFixture} instance.
     *
     * @param characterWidth the advance of each character in canvas units, {@code 0} for a font whose lines have no width
     * @param lineHeight     the line height in font units
     */
    public FixedFontFixture(float characterWidth, int lineHeight) {
        this.characterWidth = characterWidth;
        this.lineHeight     = lineHeight;
    }

    /**
     * @return the distance between the tops of two lines in font units (times the style's scale on the canvas)
     */
    @Override
    public int getLineHeight() {
        return this.lineHeight;
    }

    /**
     * @return the style of the forms without one: the font's own colour codes and kerning at one canvas unit per font unit
     */
    @Override
    public @NotNull TextStyle getDefaultStyle() {
        return TextStyle.DEFAULT;
    }

    /**
     * Measures how far the pen moves over a line in a style. The style does not change the advance.
     *
     * @param text  the line, without line breaks
     * @param style the style
     * @return the advance of the line in canvas units
     */
    @Override
    public float measure(@NotNull CharSequence text, @NotNull TextStyle style) {
        return text.length() * this.characterWidth;
    }

    /**
     * Moves the pen over a line and draws nothing.
     *
     * @param canvas the canvas
     * @param text   the line, without line breaks
     * @param x      the left edge of the pen in canvas units
     * @param y      the line top in canvas units
     * @param color  the packed {@code 0xRRGGBBAA} colour the line starts in
     * @param style  the style of the line
     * @return the pen position after the line
     */
    @Override
    public float draw(@NotNull Canvas canvas, @NotNull CharSequence text, float x, float y, int color, @NotNull TextStyle style) {
        return x + this.measure(text, style);
    }
}
