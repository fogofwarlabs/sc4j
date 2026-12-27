package org.fogofwarlabs.sc4j.engine.resource.text;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Renders a glyph's signed distance field ({@link OutlineFont#renderDistanceField}) with a padding, an edge value and a distance scale.
 */
public class DistanceFieldRendering extends GlyphRendering {
    private static final int MAXIMUM_VALUE = 0xFF;

    private final int padding;
    private final int edgeValue;
    private final float distanceScale;

    /**
     * Creates a {@link DistanceFieldRendering} instance.
     *
     * @param padding       the pixels added on each side of a glyph's bounds, at least {@code 0}
     * @param edgeValue     the value on the outline, {@code 0} to {@code 255}
     * @param distanceScale the value added per pixel of distance, greater than {@code 0}
     * @throws IllegalArgumentException if the padding is negative, the edge value is out of range or the distance scale is not positive
     */
    public DistanceFieldRendering(int padding, int edgeValue, float distanceScale) {
        if (padding < 0 || edgeValue < 0 || edgeValue > MAXIMUM_VALUE || !(distanceScale > 0)) {
            throw Exceptions.newIllegalArgumentException("Invalid distance field rendering: padding {0}, edge {1}, scale {2}",
                                                         padding, edgeValue, distanceScale);
        }

        this.padding       = padding;
        this.edgeValue     = edgeValue;
        this.distanceScale = distanceScale;
    }

    /**
     * @return the pixels added on each side of a glyph's bounds
     */
    public int getPadding() {
        return this.padding;
    }

    /**
     * @return the value on the outline
     */
    public int getEdgeValue() {
        return this.edgeValue;
    }

    /**
     * @return the value added per pixel of distance
     */
    public float getDistanceScale() {
        return this.distanceScale;
    }


    /**
     * Makes the image of a character's glyph: its signed distance field.
     *
     * @param font      the font
     * @param codePoint the Unicode code point
     * @param scale     the pixels per font unit, greater than {@code 0}
     * @return the distance field image, {@link GlyphImage#EMPTY} if the glyph has no outline
     */
    @Override
    public @NotNull GlyphImage render(@NotNull OutlineFont font, int codePoint, float scale) {
        return font.renderDistanceField(codePoint, scale, this.padding, this.edgeValue, this.distanceScale);
    }
}
