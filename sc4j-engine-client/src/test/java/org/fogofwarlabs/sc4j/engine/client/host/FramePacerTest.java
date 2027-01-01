package org.fogofwarlabs.sc4j.engine.client.host;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the frame pacer waits for the running deadline of each paced frame and not after a late frame.
 */
final class FramePacerTest {
    /**
     * A frame rate whose period, {@value #PERIOD_NANOS} ns, leaves half a period for the scheduling delays of a slow machine.
     */
    private static final int FRAMES_PER_SECOND = 20;
    private static final int PACED_FRAMES = 5;
    private static final long PERIOD_NANOS = 1_000_000_000L / FRAMES_PER_SECOND;
    private static final long LATE_FRAME_MILLIS = 3 * PERIOD_NANOS / 1_000_000L;

    @Test
    void wait_for_next_frame_should_keep_one_period_per_frame() {
        FramePacer pacer = new FramePacer();
        long started = System.nanoTime();

        for (int frame = 0; frame < PACED_FRAMES; frame++) {
            pacer.waitForNextFrame(FRAMES_PER_SECOND);
        }

        Assertions.assertTrue(System.nanoTime() - started >= PACED_FRAMES * PERIOD_NANOS);
    }

    @Test
    void wait_for_next_frame_should_not_wait_after_a_late_frame() throws InterruptedException {
        FramePacer pacer = new FramePacer();

        pacer.waitForNextFrame(FRAMES_PER_SECOND);
        Thread.sleep(LATE_FRAME_MILLIS);

        long started = System.nanoTime();

        pacer.waitForNextFrame(FRAMES_PER_SECOND);

        Assertions.assertTrue(System.nanoTime() - started < PERIOD_NANOS / 2);
    }

    @Test
    void wait_for_next_frame_should_reject_a_limit_that_is_not_positive() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new FramePacer().waitForNextFrame(0));
    }
}
