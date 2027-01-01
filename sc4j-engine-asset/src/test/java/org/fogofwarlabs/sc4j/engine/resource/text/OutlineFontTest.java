package org.fogofwarlabs.sc4j.engine.resource.text;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the size limit of glyph images.
 */
final class OutlineFontTest {
    private static final double LIMIT = OutlineFont.MAXIMUM_IMAGE_EXTENT;

    private static void assertRefused(double width, double height) {
        Assertions.assertThrows(IllegalArgumentException.class, () -> OutlineFont.checkImageSize(width, height), width + " by " + height);
    }

    @Test
    void check_image_size_should_refuse_sides_outside_the_limit() {
        Assertions.assertDoesNotThrow(() -> OutlineFont.checkImageSize(0, 0));
        Assertions.assertDoesNotThrow(() -> OutlineFont.checkImageSize(LIMIT, LIMIT));

        assertRefused(LIMIT + 1, 1);
        assertRefused(1, LIMIT + 1);
        assertRefused(-1, 1);
        assertRefused(1, -1);
        assertRefused(Double.POSITIVE_INFINITY, 1);
        assertRefused(1, Double.NaN);
    }
}
