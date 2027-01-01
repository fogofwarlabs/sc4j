package org.fogofwarlabs.sc4j.engine.game;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the tick duration: its validation, its exact forms, the duration of a number of ticks and the definition that holds it.
 */
final class TickRateTest {
    private static final int TICK_MILLIS = 40;
    private static final int TICK_MICROSECONDS = 33_600;

    @Test
    void of_millis_should_hold_the_duration_and_reject_one_below_the_minimum() {
        TickRate rate = TickRate.ofMillis(TICK_MILLIS);

        Assertions.assertEquals(TICK_MILLIS, rate.getMillis());
        Assertions.assertEquals(25L * TICK_MILLIS, rate.toMillis(25));
        Assertions.assertEquals(rate, TickRate.ofMillis(TICK_MILLIS));
        Assertions.assertNotEquals(rate, TickRate.DEFAULT);
        Assertions.assertThrows(IllegalArgumentException.class, () -> TickRate.ofMillis(0));
    }

    @Test
    void of_microseconds_should_hold_the_duration_and_reject_one_below_the_minimum() {
        TickRate rate = TickRate.ofMicroseconds(TICK_MICROSECONDS);

        Assertions.assertEquals(TICK_MICROSECONDS, rate.getMicroseconds());
        Assertions.assertEquals(TICK_MICROSECONDS / 1000 + 1, rate.getMillis(), "the milliseconds round to the nearest");
        Assertions.assertEquals(3L * TICK_MICROSECONDS, rate.toMicroseconds(3));
        Assertions.assertEquals(TickRate.ofMillis(TICK_MILLIS), TickRate.ofMicroseconds(TICK_MILLIS * 1000));
        Assertions.assertThrows(IllegalArgumentException.class, () -> TickRate.ofMicroseconds(TickRate.MINIMUM_MICROSECONDS - 1));
    }

    @Test
    void of_ticks_per_second_should_be_exact_at_sixty_and_thirty_ticks_per_second() {
        TickRate sixty = TickRate.ofTicksPerSecond(60);
        TickRate thirty = TickRate.ofTicksPerSecond(30);

        Assertions.assertEquals(1_000_000L, sixty.toMicroseconds(60));
        Assertions.assertEquals(3_600_000_000L, sixty.toMicroseconds(216_000), "an hour of ticks does not drift");
        Assertions.assertEquals(1_000_000L, thirty.toMicroseconds(30));
        Assertions.assertEquals(16_667, sixty.getMicroseconds());
        Assertions.assertEquals(17, sixty.getMillis());
        Assertions.assertEquals(33, thirty.getMillis());
        Assertions.assertEquals(60L, sixty.toTicks(1_000_000L));
        Assertions.assertEquals(61L, sixty.toTicks(1_000_001L), "the tick at or after the time");
        Assertions.assertEquals(TickRate.ofPeriod(100_000, 6), sixty, "the period is kept in lowest terms");
        Assertions.assertEquals(TickRate.DEFAULT, TickRate.ofTicksPerSecond(20));
        Assertions.assertThrows(IllegalArgumentException.class, () -> TickRate.ofTicksPerSecond(TickRate.MAXIMUM_TICKS_PER_SECOND + 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> TickRate.ofTicksPerSecond(0));
    }

    @Test
    void game_definition_should_hold_the_set_tick_rate_or_the_default() {
        TickRate rate = TickRate.ofMillis(TICK_MILLIS);

        Assertions.assertSame(TickRate.DEFAULT, new GameDefinition.Builder().build().getTickRate());
        Assertions.assertSame(rate, new GameDefinition.Builder().setTickRate(rate).build().getTickRate());
    }
}
