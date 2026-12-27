package org.fogofwarlabs.sc4j.engine.resource.text;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads a scalable font, such as a TrueType or OpenType file: its line metrics, and the advance, bearing, bounds and kerning of each character
 * in font units, and makes glyph images at any scale.
 * <p>
 * A character the font has no glyph for uses the font's missing glyph ({@code .notdef}). A scale is the pixels per font unit; a font size in
 * pixels is the scale times the {@linkplain OutlineMetrics#getUnitsPerEm() units per em}. The platform gives the reader of font files
 * ({@code ClientPlatform.getOutlineFontReader()}).
 */
public interface OutlineFont extends AutoCloseable {
    /**
     * @return the line metrics in font units
     */
    @NotNull OutlineMetrics getMetrics();

    /**
     * Tests whether the font has a glyph of its own for a character.
     *
     * @param codePoint the Unicode code point
     * @return {@code true} if the font has a glyph for the character, {@code false} if it draws the missing glyph
     */
    boolean hasGlyph(int codePoint);

    /**
     * Returns how far the pen moves after a character.
     *
     * @param codePoint the Unicode code point
     * @return the advance in font units
     */
    int getAdvance(int codePoint);

    /**
     * Returns the distance from the pen to the left edge of a character's glyph.
     *
     * @param codePoint the Unicode code point
     * @return the left side bearing in font units
     */
    int getLeftBearing(int codePoint);

    /**
     * Finds the bounding box of a character's glyph.
     *
     * @param codePoint the Unicode code point
     * @return the bounds in font units, or {@code null} if the glyph has no outline
     */
    @Nullable GlyphBounds findBounds(int codePoint);

    /**
     * Returns the kerning between two characters: the font units added to the advance of the left one when the right one follows it.
     *
     * @param leftCodePoint  the Unicode code point of the left character
     * @param rightCodePoint the Unicode code point of the right character
     * @return the kerning in font units, {@code 0} without any
     */
    int getKerning(int leftCodePoint, int rightCodePoint);


    /**
     * Rasterizes the coverage of a character's glyph: each byte is the covered share of its pixel, {@code 0} to {@code 255}. The image spans the
     * pixels the outline's points touch.
     *
     * @param codePoint the Unicode code point
     * @param scale     the pixels per font unit, greater than {@code 0}
     * @return the coverage image, {@link GlyphImage#EMPTY} if the glyph has no outline
     */
    @NotNull GlyphImage renderCoverage(int codePoint, float scale);

    /**
     * Makes the signed distance field of a character's glyph: each byte is {@code edgeValue} plus the distance from its pixel centre to the
     * outline times {@code distanceScale}, positive inside, clamped to {@code 0} to {@code 255}. The image spans the glyph's bounds widened by the
     * padding on each side.
     *
     * @param codePoint     the Unicode code point
     * @param scale         the pixels per font unit, greater than {@code 0}
     * @param padding       the pixels added on each side of the glyph's bounds
     * @param edgeValue     the value on the outline, {@code 0} to {@code 255}
     * @param distanceScale the value added per pixel of distance
     * @return the distance field image, {@link GlyphImage#EMPTY} if the glyph has no outline
     */
    @NotNull GlyphImage renderDistanceField(int codePoint, float scale, int padding, int edgeValue, float distanceScale);


    /**
     * Disposes resources.
     */
    @Override
    void close();
}
