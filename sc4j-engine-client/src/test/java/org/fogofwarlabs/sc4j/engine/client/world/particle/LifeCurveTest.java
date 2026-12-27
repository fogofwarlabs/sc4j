package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies that a life curve mixes its keyframes over the life and that the eased curve rises fast at first.
 */
final class LifeCurveTest {
    private static final float TOLERANCE = 0.05f;

    @Test
    void find_value_should_mix_the_keyframes_and_hold_the_ends() {
        LifeCurve curve = LifeCurve.of(0.25f, 2, 0.75f, 4);

        Assertions.assertEquals(2, curve.findValue(0));
        Assertions.assertEquals(4, curve.findValue(1));
        Assertions.assertEquals(3, curve.findValue(0.5f), TOLERANCE);
    }

    @Test
    void ease_out_rises_faster_than_linear_at_first() {
        Assertions.assertEquals(0.75f, LifeCurve.EASE_OUT.findValue(0.5f), TOLERANCE);
        Assertions.assertEquals(0.5f, LifeCurve.LINEAR.findValue(0.5f), TOLERANCE);
    }

    @Test
    void of_should_reject_shares_out_of_order() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> LifeCurve.of(0.5f, 1, 0.25f, 2));
        Assertions.assertThrows(IllegalArgumentException.class, () -> LifeCurve.of(0, 1, 1.5f, 2));
    }
}
