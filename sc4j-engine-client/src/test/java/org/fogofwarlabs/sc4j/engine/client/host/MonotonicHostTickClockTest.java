package org.fogofwarlabs.sc4j.engine.client.host;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the monotonic tick clock counts forward in milliseconds.
 */
final class MonotonicHostTickClockTest {
    /**
     * The longest time between two clock readings of the test, in milliseconds.
     */
    private static final int CLOCK_TOLERANCE_MILLISECONDS = 10_000;

    @Test
    void read_ticks_should_count_forward_in_milliseconds() {
        HostTickClock clock = new MonotonicHostTickClock();
        int first = clock.readTicks();
        int second = clock.readTicks();

        Assertions.assertTrue(Integer.toUnsignedLong(second - first) <= CLOCK_TOLERANCE_MILLISECONDS);
    }
}
