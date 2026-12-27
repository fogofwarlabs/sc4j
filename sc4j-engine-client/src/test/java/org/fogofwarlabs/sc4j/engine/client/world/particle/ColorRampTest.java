package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies that a colour ramp mixes its keyframes over the life and rejects keyframes out of order.
 */
final class ColorRampTest {
    @Test
    void find_color_should_mix_the_keyframes_and_hold_the_ends() {
        ColorRamp ramp = ColorRamp.of(20, 0x000000FF, 80, 0xFF0000FF);

        Assertions.assertEquals(0x000000FF, ramp.findColor(0));
        Assertions.assertEquals(0xFF0000FF, ramp.findColor(1));
        Assertions.assertEquals(0x80, ramp.findColor(0.5f) >>> 24, 4);
    }

    @Test
    void of_should_reject_shares_out_of_order() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ColorRamp.of(60, 0xFFFFFFFF, 40, 0xFFFFFFFF));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ColorRamp.of(0, 0xFFFFFFFF, 100));
    }
}
