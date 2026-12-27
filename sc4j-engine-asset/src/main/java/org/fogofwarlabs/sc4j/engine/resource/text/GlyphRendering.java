package org.fogofwarlabs.sc4j.engine.resource.text;

import org.jetbrains.annotations.NotNull;

/**
 * Makes the image of a character's glyph from an {@link OutlineFont}: what its bytes mean and how they are made. The engine gives
 * {@link CoverageRendering} and {@link DistanceFieldRendering}; a game extends them or this class for another rendering.
 */
public abstract class GlyphRendering {
    /**
     * Creates a {@link GlyphRendering} instance.
     */
    protected GlyphRendering() {
    }

    /**
     * Makes the image of a character's glyph.
     *
     * @param font      the font
     * @param codePoint the Unicode code point
     * @param scale     the pixels per font unit, greater than {@code 0}
     * @return the glyph image, {@link GlyphImage#EMPTY} if the glyph has no outline
     */
    public abstract @NotNull GlyphImage render(@NotNull OutlineFont font, int codePoint, float scale);
}
