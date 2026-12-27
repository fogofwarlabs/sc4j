package org.fogofwarlabs.sc4j.engine.resource.text;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Holds a glyph made by a {@link GlyphRendering}: one byte per pixel, row-major from the top row, placed by its offset from the pen on the
 * baseline in pixels, with y down. What a byte means is the rendering's: coverage, or a distance field. An image of zero size draws nothing,
 * for example the glyph of a space.
 */
public final class GlyphImage {
    /**
     * The image of a glyph without an outline.
     */
    public static final @NotNull GlyphImage EMPTY = new GlyphImage(0, 0, 0, 0, new byte[0]);

    private static final int BYTE_MASK = 0xFF;

    private final int width;
    private final int height;

    private final int offsetX;
    private final int offsetY;

    private final byte @NotNull [] texels;

    /**
     * Creates a {@link GlyphImage} instance. The texels are kept, not copied; the caller does not change them afterwards.
     *
     * @param width   the width in pixels, at least {@code 0}
     * @param height  the height in pixels, at least {@code 0}
     * @param offsetX the left edge right of the pen
     * @param offsetY the top edge below the baseline, negative above it
     * @param texels  the row-major texels, top row first, {@code width * height} bytes
     * @throws IllegalArgumentException if a size is negative or the texels do not match the size
     */
    public GlyphImage(int width, int height, int offsetX, int offsetY, byte @NotNull [] texels) {
        if (width < 0 || height < 0 || texels.length != width * height) {
            throw Exceptions.newIllegalArgumentException("{0} texels do not match a {1} by {2} glyph image.", texels.length, width, height);
        }

        this.width  = width;
        this.height = height;

        this.offsetX = offsetX;
        this.offsetY = offsetY;

        this.texels = texels;
    }

    /**
     * @return the width in pixels
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height in pixels
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * @return the left edge right of the pen in pixels
     */
    public int getOffsetX() {
        return this.offsetX;
    }

    /**
     * @return the top edge below the baseline in pixels, negative above it
     */
    public int getOffsetY() {
        return this.offsetY;
    }

    /**
     * @return the row-major texels, top row first, a copy
     */
    public byte @NotNull [] getTexels() {
        return this.texels.clone();
    }

    /**
     * @return {@code true} if the image has no pixels, {@code false} otherwise
     */
    public boolean isEmpty() {
        return this.texels.length == 0;
    }


    /**
     * Returns the value of one texel.
     *
     * @param x the column, from {@code 0}
     * @param y the row, from {@code 0} at the top
     * @return the texel value, {@code 0} to {@code 255}
     * @throws IndexOutOfBoundsException if the texel is outside the image
     */
    public int getTexel(int x, int y) {
        if (x < 0 || y < 0 || x >= this.width || y >= this.height) {
            throw Exceptions.newIndexOutOfBoundsException("The texel {0}, {1} is outside a {2} by {3} glyph image.", x, y, this.width, this.height);
        }

        return this.texels[y * this.width + x] & BYTE_MASK;
    }
}
