package org.fogofwarlabs.sc4j.engine.movement;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the movement flag sets add, remove and hold flags as shared values over the bits of their flags.
 */
final class MovementFlagsTest {
    @Test
    void with_and_without_should_return_the_shared_set_of_the_resulting_flags() {
        MovementFlags ordered = MovementFlags.of(MovementFlag.ORDERED);
        MovementFlags braking = ordered.with(MovementFlag.BRAKING);

        Assertions.assertTrue(braking.contains(MovementFlag.ORDERED));
        Assertions.assertTrue(braking.contains(MovementFlag.BRAKING));
        Assertions.assertFalse(braking.contains(MovementFlag.MOVING));
        Assertions.assertEquals(MovementFlag.ORDERED.getMask() | MovementFlag.BRAKING.getMask(), braking.getBits());
        Assertions.assertSame(braking, MovementFlags.of(braking.getBits()));
        Assertions.assertSame(ordered, ordered.with(MovementFlag.ORDERED));
        Assertions.assertSame(ordered, braking.without(MovementFlag.BRAKING));
        Assertions.assertSame(MovementFlags.NONE, ordered.without(MovementFlag.ORDERED));
        Assertions.assertSame(braking, ordered.with(MovementFlag.BRAKING, true));
        Assertions.assertSame(ordered, braking.with(MovementFlag.BRAKING, false));
    }

    @Test
    void none_should_hold_no_flag() {
        Assertions.assertTrue(MovementFlags.NONE.isEmpty());
        Assertions.assertEquals(0, MovementFlags.NONE.getBits());
        Assertions.assertFalse(MovementFlags.of(MovementFlag.MOVING).isEmpty());

        for (MovementFlag flag : MovementFlag.values()) {
            Assertions.assertFalse(MovementFlags.NONE.contains(flag), flag.name());
        }
    }

    @Test
    void of_should_reject_bits_that_name_no_flag() {
        int allBits = (1 << MovementFlag.values().length) - 1;

        Assertions.assertEquals(allBits, MovementFlags.of(allBits).getBits());
        Assertions.assertEquals(MovementFlags.of(allBits), MovementFlags.of(allBits).with(MovementFlag.ACCELERATING));
        Assertions.assertThrows(IllegalArgumentException.class, () -> MovementFlags.of(allBits + 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> MovementFlags.of(-1));
    }
}
