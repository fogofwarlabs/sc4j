package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Tests that the mouse and key events of a program reach the scene of a controlled client.
 */
final class InputDomainTest {
    private static final @NotNull String MOUSE = "Input.dispatchMouseEvent";
    private static final @NotNull String KEY = "Input.dispatchKeyEvent";

    private static final long INVALID_PARAMETERS = -32602;

    private static @NotNull List<InputEvent.@NotNull Type> getTypes(@NotNull List<@NotNull InputEvent> events) {
        return events.stream().map(InputEvent::getType).toList();
    }

    @Test
    void mouse_events_reach_the_scene_at_their_position(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.RecordingScene scene = new ControlledClientScenario.RecordingScene();

            scenario.start(scene);
            scenario.runFrame();
            scenario.getProgram().call(MOUSE, Map.of("type", "mousePressed", "x", 30, "y", 40, "button", "right", "modifiers", 8, "clickCount", 1));
            scenario.getProgram().call(MOUSE, Map.of("type", "mouseReleased", "x", 35, "y", 45, "button", "right"));
            scenario.getProgram().call(MOUSE, Map.of("type", "mouseWheel", "x", 35, "y", 45, "deltaY", 100));

            List<InputEvent> events = scene.getEvents();
            InputEvent pressed = events.get(1);

            Assertions.assertEquals(List.of(InputEvent.Type.POINTER_MOVED, InputEvent.Type.BUTTON_PRESSED, InputEvent.Type.POINTER_MOVED,
                                            InputEvent.Type.BUTTON_RELEASED, InputEvent.Type.POINTER_MOVED, InputEvent.Type.WHEEL_SCROLLED),
                                    getTypes(events));
            Assertions.assertEquals(PointerButton.RIGHT, pressed.findButton());
            Assertions.assertEquals(KeyModifier.SHIFT.getMask(), pressed.getModifiers());
            Assertions.assertEquals(30, pressed.getX());
            Assertions.assertEquals(40, pressed.getY());
            Assertions.assertEquals(-1, events.getLast().getVerticalOffset());
        }
    }

    @Test
    void a_window_press_does_not_change_the_double_press_of_injected_input(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();
            Map<String, Object> press = Map.of("type", "mousePressed", "x", 30, "y", 40, "button", "left");

            // The client time does not change while the game is held, so both presses are within the double-press interval.
            scenario.getProgram().call(MOUSE, press);
            scenario.getClient().getDoublePresses().press(PointerButton.LEFT, scenario.getClient().readInputTime(), 200, 200);
            scenario.getProgram().call(MOUSE, press);

            List<InputEvent> presses = scene.getEvents().stream().filter(event -> event.getType() == InputEvent.Type.BUTTON_PRESSED).toList();

            Assertions.assertEquals(List.of(false, true), presses.stream().map(InputEvent::isDoublePress).toList());
        }
    }

    @Test
    void keys_stay_down_until_they_are_released_and_type_their_text(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.RecordingScene scene = new ControlledClientScenario.RecordingScene();

            scenario.start(scene);
            scenario.runFrame();
            scenario.getProgram().call(KEY, Map.of("type", "keyDown", "code", "KeyQ", "key", "q", "text", "q"));
            scenario.getProgram().call(KEY, Map.of("type", "rawKeyDown", "code", "KeyQ"));

            Assertions.assertTrue(scenario.getClient().isKeyDown(Key.Q));

            scenario.getProgram().call(KEY, Map.of("type", "keyUp", "code", "KeyQ"));

            Assertions.assertFalse(scenario.getClient().isKeyDown(Key.Q));

            scenario.getProgram().call(KEY, Map.of("type", "rawKeyDown", "key", "Shift", "modifiers", 1 | 2 | 4 | 8));
            scenario.getProgram().call(KEY, Map.of("type", "keyUp", "key", "Shift"));
            scenario.getProgram().call("Input.insertText", Map.of("text", "a\n"));

            List<InputEvent> events = scene.getEvents();

            Assertions.assertEquals(List.of(InputEvent.Type.KEY_PRESSED, InputEvent.Type.CHARACTER_TYPED, InputEvent.Type.KEY_REPEATED,
                                            InputEvent.Type.KEY_RELEASED, InputEvent.Type.KEY_PRESSED, InputEvent.Type.KEY_RELEASED,
                                            InputEvent.Type.CHARACTER_TYPED), getTypes(events));
            Assertions.assertEquals(Key.LEFT_SHIFT, events.get(4).getKey());
            Assertions.assertEquals(KeyModifier.ALT.getMask() | KeyModifier.CONTROL.getMask() | KeyModifier.SUPER.getMask() |
                                    KeyModifier.SHIFT.getMask(), events.get(4).getModifiers());
        }
    }

    @Test
    void an_unknown_type_button_or_key_is_an_error(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.RecordingScene scene = new ControlledClientScenario.RecordingScene();
            List<Map<String, Object>> wrongMouseEvents = List.of(Map.of("type", "mouseClicked", "x", 1, "y", 1),
                                                                 Map.of("type", "mousePressed", "x", 1, "y", 1),
                                                                 Map.of("type", "mouseMoved", "x", 1));

            scenario.start(scene);

            for (Map<String, Object> parameters : wrongMouseEvents) {
                Assertions.assertEquals(INVALID_PARAMETERS, scenario.callFailing(MOUSE, parameters).get("code"), parameters::toString);
            }

            Assertions.assertEquals(INVALID_PARAMETERS, scenario.callFailing(KEY, Map.of("type", "keyDown", "code", "KeyNone")).get("code"));
            Assertions.assertTrue(scene.getEvents().isEmpty());
        }
    }

    @Test
    void find_key_should_accept_codes_characters_and_side_less_modifier_names() {
        Assertions.assertEquals(Key.Q, ControlInput.findKey("KeyQ"));
        Assertions.assertEquals(Key.Q, ControlInput.findKey("q"));
        Assertions.assertEquals(Key.Q, ControlInput.findKey("Q"));
        Assertions.assertEquals(Key.RIGHT_SHIFT, ControlInput.findKey("ShiftRight"));
        Assertions.assertEquals(Key.LEFT_SHIFT, ControlInput.findKey("Shift"));
        Assertions.assertNull(ControlInput.findKey("KeyNone"));
    }
}
