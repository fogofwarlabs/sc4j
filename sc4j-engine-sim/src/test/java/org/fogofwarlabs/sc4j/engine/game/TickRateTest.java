package org.fogofwarlabs.sc4j.engine.game;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the nominal tick duration: its validation, the duration of a number of ticks and the definition that holds it.
 */
final class TickRateTest {
    private static final int TICK_MILLISECONDS = 40;

    @Test
    void of_milliseconds_should_hold_the_duration_and_reject_one_below_the_minimum() {
        TickRate rate = TickRate.ofMilliseconds(TICK_MILLISECONDS);

        Assertions.assertEquals(TICK_MILLISECONDS, rate.getMilliseconds());
        Assertions.assertEquals(25L * TICK_MILLISECONDS, rate.toMilliseconds(25));
        Assertions.assertEquals(rate, TickRate.ofMilliseconds(TICK_MILLISECONDS));
        Assertions.assertNotEquals(rate, TickRate.DEFAULT);
        Assertions.assertThrows(IllegalArgumentException.class, () -> TickRate.ofMilliseconds(TickRate.MINIMUM_MILLISECONDS - 1));
    }

    @Test
    void game_definition_should_hold_the_set_tick_rate_or_the_default() {
        TickRate rate = TickRate.ofMilliseconds(TICK_MILLISECONDS);

        Assertions.assertSame(TickRate.DEFAULT, new GameDefinition.Builder().build().getTickRate());
        Assertions.assertSame(rate, new GameDefinition.Builder().setTickRate(rate).build().getTickRate());
    }
}
