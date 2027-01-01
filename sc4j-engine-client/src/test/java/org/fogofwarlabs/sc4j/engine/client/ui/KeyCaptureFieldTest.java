package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that a key capture field takes the next key press after a press or Enter, keeps the layer's keys while it waits, clears its key on
 * Backspace and reports the user's changes.
 */
final class KeyCaptureFieldTest {
    private static final float WIDTH = 100;
    private static final float HEIGHT = 20;

    private static final int CONTROL_AND_CAPS_LOCK = KeyModifier.CONTROL.getMask() | KeyModifier.CAPS_LOCK.getMask();

    private static @NotNull UiLayer host(@NotNull KeyCaptureField field) {
        UiLayer layer = new UiLayer("keys", Theme.EMPTY, false);

        layer.setBounds(0, 0, WIDTH, HEIGHT * 2);
        field.setBounds(0, 0, WIDTH, HEIGHT);
        layer.add(field);

        return layer;
    }

    private static boolean press(@NotNull UiLayer layer, @NotNull Key key, int modifiers) {
        return layer.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, modifiers));
    }

    @Test
    void the_next_key_press_after_enter_becomes_the_captured_key_with_its_modifiers() {
        KeyCaptureField field = new KeyCaptureField();
        UiLayer layer = host(field);
        int[] changes = new int[1];

        layer.getController().bind(field).onChanged(changed -> changes[0]++);
        layer.setFocused(field);

        Assertions.assertFalse(press(layer, Key.F5, 0), "a field that does not wait leaves other keys to the layer");

        layer.handleKey(UiKey.ENTER);

        Assertions.assertTrue(field.isWaiting());
        Assertions.assertTrue(press(layer, Key.LEFT_CONTROL, KeyModifier.CONTROL.getMask()));
        Assertions.assertTrue(field.isWaiting(), "a modifier key alone is no captured key");
        Assertions.assertTrue(press(layer, Key.F5, CONTROL_AND_CAPS_LOCK));
        Assertions.assertFalse(field.isWaiting());
        Assertions.assertEquals(Hotkey.of(Key.F5, KeyModifier.CONTROL.getMask()), field.findCapturedKey(), "the lock keys are left out");
        Assertions.assertEquals(field.findCapturedKey().toString(), field.getText());
        Assertions.assertEquals(1, changes[0]);
    }

    @Test
    void escape_stops_the_wait_without_a_change_and_without_a_cancel() {
        KeyCaptureField field = new KeyCaptureField();
        UiLayer layer = host(field);
        int[] cancels = new int[1];

        layer.getController().onCancelled(() -> cancels[0]++);
        field.setCapturedKey(Hotkey.of(Key.A));
        layer.pressAt(1, 1);
        layer.release(1, 1);

        Assertions.assertTrue(field.isWaiting(), "a press on the field makes it wait");
        Assertions.assertTrue(press(layer, Key.ESCAPE, 0));
        Assertions.assertFalse(field.isWaiting());
        Assertions.assertEquals(Hotkey.of(Key.A), field.findCapturedKey());
        Assertions.assertEquals(0, cancels[0]);
    }

    @Test
    void backspace_clears_the_captured_key_and_the_field_takes_typed_characters() {
        KeyCaptureField field = new KeyCaptureField();
        UiLayer layer = host(field);
        int[] changes = new int[1];

        layer.getController().bind(field).onChanged(changed -> changes[0]++);
        field.setCapturedKey(Hotkey.of(Key.A));
        layer.setFocused(field);

        Assertions.assertTrue(layer.handleCharacter('q'));
        Assertions.assertTrue(layer.handleKey(UiKey.BACKSPACE));
        Assertions.assertNull(field.findCapturedKey());
        Assertions.assertEquals("", field.getText());
        Assertions.assertEquals(1, changes[0]);

        layer.handleKey(UiKey.ENTER);
        layer.setFocused(null);

        Assertions.assertFalse(field.isWaiting(), "a field that loses the focus stops waiting");
    }
}
