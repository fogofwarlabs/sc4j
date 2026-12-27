package org.fogofwarlabs.sc4j.engine.resource.text;

import org.jetbrains.annotations.NotNull;

/**
 * Renders a glyph's coverage ({@link OutlineFont#renderCoverage}) and maps each byte through {@link #transfer}, which keeps it by default. A
 * game overrides {@link #transfer} for a coverage curve, for example more contrast.
 */
public class CoverageRendering extends GlyphRendering {
    /**
     * The coverage as the font rasterizes it.
     */
    public static final @NotNull CoverageRendering PLAIN = new CoverageRendering();

    private static final int MAXIMUM_COVERAGE = 0xFF;

    /**
     * Creates a {@link CoverageRendering} instance.
     */
    public CoverageRendering() {
    }

    /**
     * Makes the image of a character's glyph: its coverage, each byte mapped through {@link #transfer}.
     *
     * @param font      the font
     * @param codePoint the Unicode code point
     * @param scale     the pixels per font unit, greater than {@code 0}
     * @return the coverage image, {@link GlyphImage#EMPTY} if the glyph has no outline
     */
    @Override
    public @NotNull GlyphImage render(@NotNull OutlineFont font, int codePoint, float scale) {
        GlyphImage coverage = font.renderCoverage(codePoint, scale);

        if (coverage.isEmpty()) {
            return coverage;
        }

        byte[] texels = new byte[coverage.getWidth() * coverage.getHeight()];

        for (int y = 0; y < coverage.getHeight(); y++) {
            for (int x = 0; x < coverage.getWidth(); x++) {
                texels[y * coverage.getWidth() + x] = (byte) Math.clamp(this.transfer(coverage.getTexel(x, y)), 0, MAXIMUM_COVERAGE);
            }
        }

        return new GlyphImage(coverage.getWidth(), coverage.getHeight(), coverage.getOffsetX(), coverage.getOffsetY(), texels);
    }

    /**
     * Maps the coverage of one pixel.
     *
     * @param coverage the covered share of the pixel, {@code 0} to {@code 255}
     * @return the stored coverage, clamped to {@code 0} to {@code 255}; the given coverage by default
     */
    protected int transfer(int coverage) {
        return coverage;
    }
}
