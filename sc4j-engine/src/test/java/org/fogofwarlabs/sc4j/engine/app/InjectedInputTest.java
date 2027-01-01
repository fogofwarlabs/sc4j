package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.client.input.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the injected input of a client: held keys and buttons, the pointer position, double presses and the release of all held keys and buttons.
 */
final class InjectedInputTest {
    private static final int TIME_LIMIT = 300;
    private static final int DISTANCE_LIMIT = 4;
    private static final int CONTROL = KeyModifier.CONTROL.getMask();

    private @NotNull List<@NotNull InputEvent> events;
    private long time;
    private @NotNull DoublePressDetector windowPresses;
    private @NotNull InjectedInput input;

    @BeforeEach
    void createInput() {
        this.events        = new ArrayList<>();
        this.time          = 0;
        this.windowPresses = new DoublePressDetector(TIME_LIMIT, DISTANCE_LIMIT);
        this.input         = new InjectedInput(this.events::add, this.windowPresses, () -> this.time);
    }

    private @NotNull List<InputEvent.@NotNull Type> getTypes() {
        return this.events.stream().map(InputEvent::getType).toList();
    }


    @Test
    void keys_stay_down_until_they_are_released() {
        this.input.pressKey(Key.Q, CONTROL);
        this.input.repeatKey(Key.Q, CONTROL);
        this.input.typeCharacter('q');

        Assertions.assertTrue(this.input.isKeyDown(Key.Q));
        Assertions.assertFalse(this.input.isKeyDown(Key.W));

        this.input.releaseKey(Key.Q, 0);

        Assertions.assertFalse(this.input.isKeyDown(Key.Q));
        Assertions.assertEquals(List.of(InputEvent.Type.KEY_PRESSED, InputEvent.Type.KEY_REPEATED, InputEvent.Type.CHARACTER_TYPED,
                                        InputEvent.Type.KEY_RELEASED), this.getTypes());
        Assertions.assertEquals(Key.Q, this.events.getFirst().getKey());
        Assertions.assertEquals(CONTROL, this.events.getFirst().getModifiers());
    }

    @Test
    void button_and_wheel_events_have_the_pointer_position_also_outside_the_framebuffer() {
        this.input.movePointer(-20, 5000);
        this.input.pressButton(PointerButton.RIGHT, CONTROL);
        this.input.releaseButton(PointerButton.RIGHT, 0);
        this.input.scrollWheel(1, -2);

        Assertions.assertEquals(List.of(InputEvent.Type.POINTER_MOVED, InputEvent.Type.BUTTON_PRESSED, InputEvent.Type.BUTTON_RELEASED,
                                        InputEvent.Type.WHEEL_SCROLLED), this.getTypes());

        for (InputEvent event : this.events) {
            Assertions.assertEquals(-20, event.getX());
            Assertions.assertEquals(5000, event.getY());
        }
    }

    @Test
    void a_separate_detector_uses_the_interval_and_distance_of_the_window_and_ignores_its_presses() {
        InjectedInput separate = new InjectedInput(this.events::add, this.windowPresses, () -> this.time);

        separate.separateDoublePresses();
        separate.pressButton(PointerButton.LEFT, 0);
        this.windowPresses.press(PointerButton.LEFT, this.time, 200, 200);
        separate.pressButton(PointerButton.LEFT, 0);

        this.windowPresses.setTimeLimit(1);
        this.time++;
        separate.pressButton(PointerButton.LEFT, 0);

        this.windowPresses.setTimeLimit(TIME_LIMIT);
        this.windowPresses.setDistanceLimit(0);
        separate.movePointer(1, 0);
        separate.pressButton(PointerButton.LEFT, 0);

        List<InputEvent> presses = this.events.stream().filter(event -> event.getType() == InputEvent.Type.BUTTON_PRESSED).toList();

        Assertions.assertEquals(List.of(false, true, false, false), presses.stream().map(InputEvent::isDoublePress).toList());
    }

    @Test
    void a_second_press_in_time_and_near_the_first_is_a_double_press() {
        this.input.pressButton(PointerButton.LEFT, 0);
        this.time += TIME_LIMIT - 1;
        this.input.pressButton(PointerButton.LEFT, 0);
        this.time += TIME_LIMIT;
        this.input.pressButton(PointerButton.LEFT, 0);
        this.input.movePointer(DISTANCE_LIMIT + 1, 0);
        this.input.pressButton(PointerButton.LEFT, 0);

        Assertions.assertEquals(List.of(false, true, false, false),
                                this.events.stream().filter(event -> event.getType() == InputEvent.Type.BUTTON_PRESSED)
                                           .map(InputEvent::isDoublePress).toList());
    }

    @Test
    void release_all_should_release_the_held_keys_and_buttons_once() {
        this.input.pressKey(Key.A, 0);
        this.input.pressKey(Key.B, 0);
        this.input.releaseKey(Key.B, 0);
        this.input.pressButton(PointerButton.LEFT, 0);
        this.events.clear();

        this.input.releaseAll();
        this.input.releaseAll();

        Assertions.assertFalse(this.input.isKeyDown(Key.A));
        Assertions.assertEquals(List.of(InputEvent.Type.BUTTON_RELEASED, InputEvent.Type.KEY_RELEASED), this.getTypes());
        Assertions.assertEquals(PointerButton.LEFT, this.events.getFirst().findButton());
        Assertions.assertEquals(Key.A, this.events.getLast().getKey());
    }
}
