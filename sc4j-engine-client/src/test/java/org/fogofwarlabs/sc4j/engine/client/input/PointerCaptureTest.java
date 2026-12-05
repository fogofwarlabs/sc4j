package org.fogofwarlabs.sc4j.engine.client.input;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the pointer capture: the running drag follows the moves without taking them, takes every release and ends on the release it accepts,
 * and a cancel or a new drag drops it without its release action.
 */
final class PointerCaptureTest {
    private static final float FIRST_X = 10;
    private static final float FIRST_Y = 20;
    private static final float SECOND_X = 30;
    private static final float SECOND_Y = 40;

    /**
     * Records what the capture hands to it and ends on the left release.
     */
    private static final class RecordingDrag implements PointerDrag {
        private final @NotNull String name;
        private final @NotNull List<@NotNull String> events;

        private RecordingDrag(@NotNull String name, @NotNull List<@NotNull String> events) {
            this.name   = name;
            this.events = events;
        }

        /**
         * Follows a pointer move while the drag runs.
         *
         * @param x the pointer column
         * @param y the pointer row
         */
        @Override
        public void move(float x, float y) {
            this.events.add(this.name + " move " + (int) x + " " + (int) y);
        }

        /**
         * Takes a button release while the drag runs and runs the drag's release action if the release ends the drag.
         *
         * @param event the button release
         * @return {@code true} if the release ended the drag, {@code false} if the drag goes on
         */
        @Override
        public boolean release(@NotNull InputEvent event) {
            this.events.add(this.name + " release " + event.getButton());

            return event.getButton() == PointerButton.LEFT;
        }

        /**
         * Drops the drag without its release action.
         */
        @Override
        public void cancel() {
            this.events.add(this.name + " cancel");
        }
    }

    @Test
    void handle_input_should_follow_a_move_without_taking_it() {
        List<String> events = new ArrayList<>();
        PointerCapture capture = new PointerCapture();

        capture.begin(new RecordingDrag("drag", events));

        Assertions.assertFalse(capture.handleInput(InputEvent.createPointerMoved(FIRST_X, FIRST_Y)), "a move is not taken");
        Assertions.assertFalse(capture.handleInput(InputEvent.createButtonPressed(PointerButton.RIGHT, 0, FIRST_X, FIRST_Y, false)));
        Assertions.assertEquals(List.of("drag move 10 20"), events);
        Assertions.assertTrue(capture.isCaptured());
    }

    @Test
    void handle_input_should_end_the_drag_only_on_a_release_the_drag_accepts() {
        List<String> events = new ArrayList<>();
        PointerCapture capture = new PointerCapture();
        RecordingDrag drag = new RecordingDrag("drag", events);

        capture.begin(drag);

        Assertions.assertTrue(capture.handleInput(InputEvent.createButtonReleased(PointerButton.RIGHT, 0, FIRST_X, FIRST_Y)),
                              "every release is taken");
        Assertions.assertSame(drag, capture.getDrag(), "the right release does not end the drag");
        Assertions.assertTrue(capture.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, SECOND_X, SECOND_Y)));
        Assertions.assertFalse(capture.isCaptured());
        Assertions.assertFalse(capture.handleInput(InputEvent.createPointerMoved(SECOND_X, SECOND_Y)));
        Assertions.assertFalse(capture.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, SECOND_X, SECOND_Y)),
                               "without a drag nothing is taken");
        Assertions.assertEquals(List.of("drag release RIGHT", "drag release LEFT"), events);
    }

    @Test
    void cancel_should_drop_the_drag_without_its_release() {
        List<String> events = new ArrayList<>();
        PointerCapture capture = new PointerCapture();

        capture.begin(new RecordingDrag("drag", events));
        capture.cancel();

        Assertions.assertFalse(capture.isCaptured());
        Assertions.assertNull(capture.getDrag());
        Assertions.assertFalse(capture.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, FIRST_X, FIRST_Y)));
        Assertions.assertEquals(List.of("drag cancel"), events);
    }

    @Test
    void begin_should_cancel_the_running_drag() {
        List<String> events = new ArrayList<>();
        PointerCapture capture = new PointerCapture();
        RecordingDrag second = new RecordingDrag("second", events);

        capture.begin(new RecordingDrag("first", events));
        capture.begin(second);
        capture.handleInput(InputEvent.createPointerMoved(SECOND_X, SECOND_Y));

        Assertions.assertSame(second, capture.getDrag());
        Assertions.assertEquals(List.of("first cancel", "second move 30 40"), events);
    }

    @Test
    void cancel_should_do_nothing_without_a_drag() {
        PointerCapture capture = new PointerCapture();

        capture.cancel();

        Assertions.assertFalse(capture.isCaptured());
        Assertions.assertNull(capture.getDrag());
    }
}
