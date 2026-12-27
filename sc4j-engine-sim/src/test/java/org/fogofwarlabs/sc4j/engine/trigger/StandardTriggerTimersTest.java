package org.fogofwarlabs.sc4j.engine.trigger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that a paused timer of {@link StandardTriggerTimers} keeps its time until it is resumed.
 */
final class StandardTriggerTimersTest {
    @Test
    void a_paused_timer_should_keep_its_time_while_the_others_count_down() {
        TriggerTimers timers = new StandardTriggerTimers(2);

        timers.set(0, 10);
        timers.set(1, 10);
        timers.setPaused(0, true);
        timers.countDown(3);

        Assertions.assertTrue(timers.isPaused(0));
        Assertions.assertFalse(timers.isPaused(1));
        Assertions.assertEquals(10, timers.get(0));
        Assertions.assertEquals(7, timers.get(1));

        timers.setPaused(0, false);
        timers.countDown(3);

        Assertions.assertEquals(7, timers.get(0));
    }

    @Test
    void setting_a_paused_timer_should_leave_it_paused() {
        TriggerTimers timers = new StandardTriggerTimers(1);

        timers.setPaused(0, true);
        timers.set(0, 5);
        timers.countDown(1);

        Assertions.assertTrue(timers.isPaused(0));
        Assertions.assertEquals(5, timers.get(0));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> timers.setPaused(1, true));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> timers.isPaused(-1));
    }
}
