package org.fogofwarlabs.sc4j.engine.resource.text;

import org.fogofwarlabs.sc4j.engine.resource.test.TestFontUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.*;
import java.io.IOException;

/**
 * Tests the glyph metrics, kerning, coverage and distance fields of fonts read with the JDK.
 */
final class AwtOutlineFontTest {
    /**
     * The pixels per font unit of the rendered glyphs: {@code 31.25} pixels per em, so no glyph edge falls on a whole pixel.
     */
    private static final float SCALE = 1f / 32;
    /**
     * The pixels per font unit that make the tallest glyph image one pixel higher than the limit.
     */
    private static final float TOO_LARGE_SCALE = (OutlineFont.MAXIMUM_IMAGE_EXTENT + 1f) / (TestFontUtils.B_TOP - TestFontUtils.B_BOTTOM);

    private static int floor(int units) {
        return (int) Math.floor(units * SCALE);
    }

    private static int ceil(int units) {
        return (int) Math.ceil(units * SCALE);
    }

    @Test
    void read_should_take_the_metrics_of_the_font_file() throws IOException {
        try (AwtOutlineFont font = AwtOutlineFont.read(TestFontUtils.createFont())) {
            Assertions.assertEquals(TestFontUtils.UNITS_PER_EM, font.getMetrics().getUnitsPerEm());
            Assertions.assertEquals(TestFontUtils.WINDOWS_DESCENT, font.getMetrics().getWindowsDescent());
        }
    }

    @Test
    void read_should_reject_a_file_without_a_font() {
        Assertions.assertThrows(IOException.class, () -> AwtOutlineFont.read(new byte[]{1, 2, 3, 4}));
    }

    @Test
    void glyph_metrics_come_from_the_font_file() throws IOException {
        try (AwtOutlineFont font = AwtOutlineFont.read(TestFontUtils.createFont())) {
            Assertions.assertTrue(font.hasGlyph(TestFontUtils.LETTER_A));
            Assertions.assertFalse(font.hasGlyph(TestFontUtils.MISSING));
            Assertions.assertEquals(TestFontUtils.A_ADVANCE, font.getAdvance(TestFontUtils.LETTER_A));
            Assertions.assertEquals(TestFontUtils.SPACE_ADVANCE, font.getAdvance(TestFontUtils.SPACE));
            Assertions.assertEquals(TestFontUtils.MISSING_ADVANCE, font.getAdvance(TestFontUtils.MISSING));
            Assertions.assertEquals(TestFontUtils.B_LEFT, font.getLeftBearing(TestFontUtils.LETTER_B));

            GlyphBounds bounds = font.findBounds(TestFontUtils.LETTER_B);

            Assertions.assertNotNull(bounds);
            Assertions.assertEquals(TestFontUtils.B_LEFT, bounds.getLeft());
            Assertions.assertEquals(TestFontUtils.B_BOTTOM, bounds.getBottom());
            Assertions.assertEquals(TestFontUtils.B_RIGHT, bounds.getRight());
            Assertions.assertEquals(TestFontUtils.B_TOP, bounds.getTop());
            Assertions.assertNull(font.findBounds(TestFontUtils.SPACE));
        }
    }

    @Test
    void get_kerning_should_read_the_kern_pair() throws IOException {
        try (AwtOutlineFont font = AwtOutlineFont.read(TestFontUtils.createFont())) {
            Assertions.assertEquals(TestFontUtils.A_B_KERNING, font.getKerning(TestFontUtils.LETTER_A, TestFontUtils.LETTER_B));
            Assertions.assertEquals(0, font.getKerning(TestFontUtils.LETTER_B, TestFontUtils.LETTER_A));
        }
    }

    @Test
    void render_coverage_should_fill_the_rectangle_on_the_baseline() throws IOException {
        try (AwtOutlineFont font = AwtOutlineFont.read(TestFontUtils.createFont())) {
            GlyphImage image = font.renderCoverage(TestFontUtils.LETTER_B, SCALE);

            Assertions.assertEquals(floor(TestFontUtils.B_LEFT), image.getOffsetX());
            Assertions.assertEquals(floor(-TestFontUtils.B_TOP), image.getOffsetY());
            Assertions.assertEquals(ceil(TestFontUtils.B_RIGHT) - floor(TestFontUtils.B_LEFT), image.getWidth());
            Assertions.assertEquals(ceil(-TestFontUtils.B_BOTTOM) - floor(-TestFontUtils.B_TOP), image.getHeight());
            Assertions.assertEquals(0xFF, image.getTexel(image.getWidth() / 2, image.getHeight() / 2));
            Assertions.assertSame(GlyphImage.EMPTY, font.renderCoverage(TestFontUtils.SPACE, SCALE));
        }
    }

    @Test
    void a_glyph_that_is_too_large_should_not_be_drawn() throws IOException {
        float scale = OutlineFont.MAXIMUM_IMAGE_EXTENT / (float) (TestFontUtils.A_TOP - TestFontUtils.A_BOTTOM) + 1;

        try (AwtOutlineFont font = AwtOutlineFont.read(TestFontUtils.createFont())) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> font.renderCoverage(TestFontUtils.LETTER_A, scale));
            Assertions.assertThrows(IllegalArgumentException.class, () -> font.renderDistanceField(TestFontUtils.LETTER_A, scale, 1, 128, 32));
        }
    }

    @Test
    void render_distance_field_should_rise_from_outside_to_inside() throws IOException {
        int padding = 3;
        int edge = 128;

        try (AwtOutlineFont font = AwtOutlineFont.read(TestFontUtils.createFont())) {
            GlyphImage field = font.renderDistanceField(TestFontUtils.LETTER_A, SCALE, padding, edge, 32);
            int middle = field.getHeight() / 2;

            Assertions.assertEquals(ceil(TestFontUtils.A_RIGHT) - floor(TestFontUtils.A_LEFT) + 2 * padding, field.getWidth());
            Assertions.assertEquals(floor(TestFontUtils.A_LEFT) - padding, field.getOffsetX());
            Assertions.assertTrue(field.getTexel(0, middle) < edge);
            Assertions.assertTrue(field.getTexel(field.getWidth() / 2, middle) > edge);
            Assertions.assertTrue(field.getTexel(0, middle) < field.getTexel(1, middle));
        }
    }

    @ParameterizedTest
    @ValueSource(floats = {TOO_LARGE_SCALE, 1.0e6f, Float.MAX_VALUE, Float.POSITIVE_INFINITY, Float.NaN})
    void render_should_refuse_an_image_larger_than_the_limit(float scale) throws IOException {
        try (AwtOutlineFont font = AwtOutlineFont.read(TestFontUtils.createFont())) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> font.renderCoverage(TestFontUtils.LETTER_B, scale));
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> font.renderDistanceField(TestFontUtils.LETTER_B, scale, 3, 128, 32));
        }
    }

    @Test
    void jdk_font_without_a_file_measures_with_its_own_line_metrics() {
        try (AwtOutlineFont font = new AwtOutlineFont(new Font(Font.DIALOG, Font.PLAIN, 14))) {
            OutlineMetrics metrics = font.getMetrics();

            Assertions.assertEquals(AwtOutlineFont.JDK_FONT_UNITS_PER_EM, metrics.getUnitsPerEm());
            Assertions.assertTrue(metrics.getAscender() > 0);
            Assertions.assertTrue(metrics.getDescender() < 0);
            Assertions.assertTrue(font.getAdvance('M') > 0);
        }
    }
}
