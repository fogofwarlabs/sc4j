package org.fogofwarlabs.sc4j.engine.game;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests the game time of ticks: minutes and seconds, hours from one hour on, and the tick read back from a game time.
 */
final class GameTimeUtilsTest {
    private static final @NotNull TickRate TICK_RATE = TickRate.ofMilliseconds(50);

    @ParameterizedTest
    @CsvSource({"0, 0:00", "19, 0:00", "20, 0:01", "4760, 3:58", "72000, 1:00:00", "74400, 1:02:00"})
    void format_should_write_minutes_and_seconds_and_hours_from_one_hour_on(int ticks, @NotNull String time) {
        Assertions.assertEquals(time, GameTimeUtils.format(ticks, TICK_RATE));
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "90, 1800", "1:30, 1800", "3:58, 4760", "1:02:05, 74500", "1:60, -1", "x, -1", "1:2:3:4, -1", "-5, -1"})
    void parse_should_read_seconds_minutes_and_hours_as_the_first_tick_at_or_after_them(@NotNull String text, int tick) {
        Assertions.assertEquals(tick, GameTimeUtils.parse(text, TICK_RATE));
    }
}
