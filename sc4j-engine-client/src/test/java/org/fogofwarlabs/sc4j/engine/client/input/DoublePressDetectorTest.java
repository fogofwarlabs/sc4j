package org.fogofwarlabs.sc4j.engine.client.input;

import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the pairing of button presses into double presses.
 */
final class DoublePressDetectorTest {
    private static final long START = 10_000;
    private static final long SHORT_DELAY = 200;
    private static final int X = 40;
    private static final int Y = 30;

    @Test
    void press_should_pair_presses_near_each_other_within_the_interval() {
        DoublePressDetector detector = new DoublePressDetector();

        Assertions.assertFalse(detector.press(PointerButton.LEFT, START, X, Y));
        Assertions.assertTrue(detector.press(PointerButton.LEFT, START + SHORT_DELAY, X, Y));
        Assertions.assertFalse(detector.press(PointerButton.LEFT, START + SHORT_DELAY * 2, X, Y), "a pair starts over");
        Assertions.assertFalse(detector.press(PointerButton.LEFT, START + SHORT_DELAY * 2 + DoublePressDetector.DEFAULT_TIME_LIMIT, X, Y),
                               "too late");
        Assertions.assertTrue(detector.press(PointerButton.LEFT, START + SHORT_DELAY * 3 + DoublePressDetector.DEFAULT_TIME_LIMIT, X + 1, Y - 1),
                              "a small movement of the hand");
    }

    @Test
    void press_should_pair_no_presses_farther_apart_than_the_distance() {
        int distance = DoublePressDetector.DEFAULT_DISTANCE_LIMIT;
        DoublePressDetector detector = new DoublePressDetector();

        Assertions.assertFalse(detector.press(PointerButton.LEFT, START, X, Y));
        Assertions.assertFalse(detector.press(PointerButton.LEFT, START + 1, X + distance + 1, Y), "too far across");
        Assertions.assertFalse(detector.press(PointerButton.LEFT, START + 2, X + distance + 1, Y + distance + 1), "too far down");
        Assertions.assertTrue(detector.press(PointerButton.LEFT, START + 3, X + 1, Y + 1), "as far as the distance on both axes");
    }

    @Test
    void press_should_need_the_same_pixel_at_a_distance_of_zero() {
        DoublePressDetector detector = new DoublePressDetector();

        detector.setDistanceLimit(0);

        Assertions.assertEquals(0, detector.getDistanceLimit());
        Assertions.assertFalse(detector.press(PointerButton.LEFT, START, X, Y));
        Assertions.assertFalse(detector.press(PointerButton.LEFT, START + 1, X + 1, Y));
        Assertions.assertTrue(detector.press(PointerButton.LEFT, START + 2, X + 1, Y));
        Assertions.assertThrows(IllegalArgumentException.class, () -> detector.setDistanceLimit(-1));
    }

    @Test
    void press_should_track_buttons_separately_and_ignore_other_buttons() {
        DoublePressDetector detector = new DoublePressDetector(SHORT_DELAY * 2, 0);

        Assertions.assertFalse(detector.press(PointerButton.LEFT, START, X, Y));
        Assertions.assertFalse(detector.press(PointerButton.RIGHT, START + 1, X, Y));
        Assertions.assertFalse(detector.press(PointerButton.BUTTON_4, START + 2, X + 1, Y), "other buttons leave the state");
        Assertions.assertFalse(detector.press(PointerButton.BUTTON_4, START + 3, X + 1, Y));
        Assertions.assertTrue(detector.press(PointerButton.LEFT, START + SHORT_DELAY, X, Y));
        Assertions.assertTrue(detector.press(PointerButton.RIGHT, START + SHORT_DELAY, X, Y));
        Assertions.assertEquals(SHORT_DELAY * 2, detector.getTimeLimit());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new DoublePressDetector(0, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new DoublePressDetector(SHORT_DELAY, -1));
    }

    @Test
    void set_time_limit_should_apply_to_the_next_press() {
        DoublePressDetector detector = new DoublePressDetector();

        Assertions.assertFalse(detector.press(PointerButton.LEFT, START, X, Y));

        detector.setTimeLimit(SHORT_DELAY);

        Assertions.assertFalse(detector.press(PointerButton.LEFT, START + SHORT_DELAY, X, Y), "the shorter interval has passed");
        Assertions.assertTrue(detector.press(PointerButton.LEFT, START + SHORT_DELAY + 1, X, Y));
        Assertions.assertThrows(IllegalArgumentException.class, () -> detector.setTimeLimit(0));
    }

    @Test
    void saved_presses_should_keep_their_age_at_a_later_time() {
        DoublePressDetector detector = new DoublePressDetector();
        long[] time = {START};

        Assertions.assertFalse(detector.press(PointerButton.LEFT, START, X, Y));

        time[0] = START + SHORT_DELAY;

        StatePart.SavedValues saved = detector.savePresses(() -> time[0]);

        for (int count = 0; count < 2; count++) {
            time[0] += DoublePressDetector.DEFAULT_TIME_LIMIT * 2;

            Assertions.assertFalse(detector.press(PointerButton.RIGHT, time[0], X * 2, Y));

            saved.restore();

            Assertions.assertFalse(detector.press(PointerButton.RIGHT, time[0], X, Y), "a press after the save is dropped");
            Assertions.assertTrue(detector.press(PointerButton.LEFT, time[0] + SHORT_DELAY, X, Y), "the press before the save pairs");
        }
    }
}
