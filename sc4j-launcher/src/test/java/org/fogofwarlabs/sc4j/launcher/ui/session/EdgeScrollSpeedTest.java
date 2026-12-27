package org.fogofwarlabs.sc4j.launcher.ui.session;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests {@link EdgeScrollSpeed}: no scroll between the edges, a speed proportional to the distance past an edge in its direction, the top
 * speed and the step of a time.
 */
final class EdgeScrollSpeedTest {
    private static final @NotNull EdgeScrollSpeed SPEED = new EdgeScrollSpeed(10.0, 500.0);
    private static final double DELTA = 1e-9;
    private static final long HALF_SECOND_NANOS = 500_000_000L;

    @Test
    void speed_should_be_zero_between_the_edges_and_grow_with_the_distance_past_an_edge() {
        Assertions.assertEquals(0.0, SPEED.getPixelsPerSecond(0), DELTA);
        Assertions.assertEquals(100.0, SPEED.getPixelsPerSecond(10), DELTA);
        Assertions.assertEquals(200.0, SPEED.getPixelsPerSecond(20), DELTA);
        Assertions.assertEquals(-100.0, SPEED.getPixelsPerSecond(-10), DELTA, "above the top edge the list scrolls up");
    }

    @Test
    void speed_should_stop_at_the_top_speed() {
        Assertions.assertEquals(500.0, SPEED.getPixelsPerSecond(80), DELTA);
        Assertions.assertEquals(-500.0, SPEED.getPixelsPerSecond(-80), DELTA);
    }

    @Test
    void step_should_be_the_speed_times_the_time() {
        Assertions.assertEquals(50.0, SPEED.getStep(10, HALF_SECOND_NANOS), DELTA);
        Assertions.assertEquals(0.0, SPEED.getStep(0, HALF_SECOND_NANOS), DELTA);
    }
}
