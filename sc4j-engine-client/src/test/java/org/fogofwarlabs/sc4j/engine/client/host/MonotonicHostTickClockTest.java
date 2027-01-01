package org.fogofwarlabs.sc4j.engine.client.host;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Iterator;
import java.util.List;

/**
 * Tests that the monotonic tick clock counts forward in milliseconds, and the elapsed ticks a clock reads by default.
 */
final class MonotonicHostTickClockTest {
    /**
     * The longest time between two clock readings of the test, in milliseconds.
     */
    private static final int CLOCK_TOLERANCE_MILLIS = 10_000;

    @Test
    void read_ticks_should_count_forward_in_milliseconds() {
        HostTickClock clock = new MonotonicHostTickClock();
        int first = clock.readTicks();
        int second = clock.readTicks();

        Assertions.assertTrue(Integer.toUnsignedLong(second - first) <= CLOCK_TOLERANCE_MILLIS);
        Assertions.assertTrue(Integer.toUnsignedLong(clock.readElapsedTicks()) <= CLOCK_TOLERANCE_MILLIS);
    }

    @Test
    void read_elapsed_ticks_should_be_the_wrapped_difference_of_two_readings() {
        Iterator<Integer> readings = List.of(100, 116, -1, 2).iterator();
        HostTickClock clock = readings::next;

        Assertions.assertEquals(16, clock.readElapsedTicks());
        Assertions.assertEquals(3, clock.readElapsedTicks(), "the counter wraps between the readings");
    }
}
