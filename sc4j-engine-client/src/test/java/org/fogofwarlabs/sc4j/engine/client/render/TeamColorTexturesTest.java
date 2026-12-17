package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelLayer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that a team coloured picture drawn through its mask shows the colours of the picture composed in the team colour.
 */
final class TeamColorTexturesTest {
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;
    private static final int TEAM_COLOR = 0x2040E0;
    private static final int GRAY = 0xFF808080;
    private static final int TRANSLUCENT_ORANGE = 0x80FF8000;

    private static final int FULL_MASK = 255;
    private static final int HALF_MASK = 128;

    private static final int CHANNEL_MASK = 0xFF;
    private static final int CHANNEL_BITS = 8;
    /**
     * The largest difference of a channel between the masked and the composed drawing, which round differently.
     */
    private static final int CHANNEL_TOLERANCE = 2;

    private static void assertClose(int expected, int actual) {
        for (int shift = 0; shift < Integer.SIZE; shift += CHANNEL_BITS) {
            int difference = Math.abs((expected >>> shift & CHANNEL_MASK) - (actual >>> shift & CHANNEL_MASK));

            Assertions.assertTrue(difference <= CHANNEL_TOLERANCE, () -> Integer.toHexString(expected) + " / " + Integer.toHexString(actual));
        }
    }

    @Test
    void draw_should_show_the_composed_colours_through_the_mask() {
        int[] colors = {GRAY, TRANSLUCENT_ORANGE};
        byte[] mask = {(byte) FULL_MASK, (byte) HALF_MASK};
        Picture picture = new Picture(colors.length, 1, PixelLayer.ofRgba(colors), PixelLayer.ofAlpha(mask), 0, 0, 0, 0, 0, 0);
        ImageCanvas maskedCanvas = new ImageCanvas(colors.length, 1);
        ImageCanvas composedCanvas = new ImageCanvas(colors.length, 1);

        try (TeamColorTextures masked = new TeamColorTextures(maskedCanvas);
             TeamColorTextures composed = new TeamColorTextures(composedCanvas)) {
            maskedCanvas.begin(colors.length, 1);
            masked.draw(picture, TEAM_COLOR, 0, 0, colors.length, 1, 0, 0, 1, 1, OPAQUE_WHITE);
            maskedCanvas.end();

            composedCanvas.begin(colors.length, 1);
            composedCanvas.drawTexture(composed.getTexture(picture, TEAM_COLOR), 0, 0, colors.length, 1, OPAQUE_WHITE);
            composedCanvas.end();
        }

        for (int column = 0; column < colors.length; column++) {
            assertClose(composedCanvas.getImage().getRGB(column, 0), maskedCanvas.getImage().getRGB(column, 0));
        }
    }
}
