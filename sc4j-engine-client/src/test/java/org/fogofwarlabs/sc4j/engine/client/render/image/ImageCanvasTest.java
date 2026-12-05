package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the software canvas adds a team colour through a mask on the CPU and draws into no window target but its own device's.
 */
final class ImageCanvasTest {
    private static final int SIZE = 1;
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;
    /**
     * The picture's pixel, packed {@code 0xAARRGGBB}.
     */
    private static final int PIXEL = 0xFF204060;
    /**
     * The mask's pixel: a weight of {@code 128} in every channel.
     */
    private static final int HALF_WEIGHT_MASK = 0xFF808080;
    private static final int TEAM_COLOR = 0x4080C0;
    /**
     * The pixel plus half of the team colour in each channel.
     */
    private static final int MASKED_PIXEL = 0xFF4080C0;

    @Test
    void draw_texture_should_add_the_team_colour_weighted_by_the_mask() {
        ImageCanvas canvas = new ImageCanvas(SIZE, SIZE);
        Texture texture = canvas.uploadTexture(SIZE, SIZE, new int[]{PIXEL});
        Texture mask = canvas.uploadTexture(SIZE, SIZE, new int[]{HALF_WEIGHT_MASK});

        canvas.begin(SIZE, SIZE);
        canvas.drawTexture(texture, mask, TEAM_COLOR, 0, 0, SIZE, SIZE, 0, 0, 1, 1, OPAQUE_WHITE);
        canvas.end();

        Assertions.assertTrue(canvas.supportsTeamColorMask());
        Assertions.assertEquals(MASKED_PIXEL, canvas.getImage().getRGB(0, 0));
    }

    @Test
    void begin_should_refuse_the_window_target_of_another_device() {
        ImageCanvas canvas = new ImageCanvas(SIZE, SIZE);
        RenderTarget otherWindow = new ImageGraphicsDevice(SIZE, SIZE).getWindowTarget();

        Assertions.assertThrows(IllegalArgumentException.class, () -> canvas.begin(otherWindow, SIZE, SIZE));
        Assertions.assertDoesNotThrow(() -> canvas.begin(canvas.getDevice().getWindowTarget(), SIZE, SIZE));

        canvas.end();
    }
}
