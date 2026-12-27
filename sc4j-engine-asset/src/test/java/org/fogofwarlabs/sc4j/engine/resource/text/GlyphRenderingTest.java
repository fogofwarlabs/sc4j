package org.fogofwarlabs.sc4j.engine.resource.text;

import org.fogofwarlabs.sc4j.engine.resource.test.TestFontUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the coverage curve of a coverage rendering and the arguments a distance field rendering passes to the font.
 */
final class GlyphRenderingTest {
    private static final float SCALE = 1f / 32;

    /**
     * Inverts the coverage.
     */
    private static final class InvertedRendering extends CoverageRendering {
        @Override
        protected int transfer(int coverage) {
            return 0xFF - coverage;
        }
    }

    private static void assertSameImage(@NotNull GlyphImage expected, @NotNull GlyphImage actual) {
        Assertions.assertEquals(expected.getWidth(), actual.getWidth());
        Assertions.assertEquals(expected.getHeight(), actual.getHeight());
        Assertions.assertEquals(expected.getOffsetX(), actual.getOffsetX());
        Assertions.assertEquals(expected.getOffsetY(), actual.getOffsetY());
    }

    @Test
    void coverage_rendering_maps_each_texel_through_its_transfer() throws IOException {
        try (AwtOutlineFont font = AwtOutlineFont.read(TestFontUtils.createFont())) {
            GlyphImage plain = CoverageRendering.PLAIN.render(font, TestFontUtils.LETTER_A, SCALE);
            GlyphImage inverted = new InvertedRendering().render(font, TestFontUtils.LETTER_A, SCALE);

            assertSameImage(plain, inverted);
            Assertions.assertArrayEquals(font.renderCoverage(TestFontUtils.LETTER_A, SCALE).getTexels(), plain.getTexels());

            for (int y = 0; y < plain.getHeight(); y++) {
                for (int x = 0; x < plain.getWidth(); x++) {
                    Assertions.assertEquals(0xFF - plain.getTexel(x, y), inverted.getTexel(x, y));
                }
            }
        }
    }

    @Test
    void distance_field_rendering_makes_the_font_field_of_its_arguments() throws IOException {
        DistanceFieldRendering rendering = new DistanceFieldRendering(2, 180, 13);

        try (AwtOutlineFont font = AwtOutlineFont.read(TestFontUtils.createFont())) {
            GlyphImage expected = font.renderDistanceField(TestFontUtils.LETTER_B, SCALE, 2, 180, 13);
            GlyphImage field = rendering.render(font, TestFontUtils.LETTER_B, SCALE);

            assertSameImage(expected, field);
            Assertions.assertArrayEquals(expected.getTexels(), field.getTexels());
        }
    }

    @Test
    void distance_field_rendering_rejects_invalid_arguments() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new DistanceFieldRendering(-1, 180, 13));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new DistanceFieldRendering(2, 256, 13));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new DistanceFieldRendering(2, 180, 0));
    }
}
