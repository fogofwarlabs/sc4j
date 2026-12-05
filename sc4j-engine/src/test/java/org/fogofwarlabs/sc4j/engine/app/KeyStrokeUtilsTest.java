package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.manifest.settings.KeyBindings;
import org.fogofwarlabs.sc4j.manifest.settings.KeyStroke;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

/**
 * Tests the mapping between the key strokes of a mod's key bindings and the client's hotkeys: named keys, characters and modifier masks both
 * ways, and a binding's hotkey that a key event of the player's layout matches.
 */
final class KeyStrokeUtilsTest {
    @Test
    void a_named_key_stroke_becomes_the_hotkey_of_that_key_and_back() {
        KeyStroke stroke = KeyStroke.of("F10", KeyStroke.CONTROL | KeyStroke.SHIFT);
        Hotkey hotkey = KeyStrokeUtils.toHotkey(stroke);

        Assertions.assertEquals(Hotkey.of(Key.F10, KeyModifier.CONTROL.getMask() | KeyModifier.SHIFT.getMask()), hotkey);
        Assertions.assertEquals(stroke, KeyStrokeUtils.toKeyStroke(hotkey));
        Assertions.assertNull(KeyStrokeUtils.toHotkey(KeyStroke.of("NO_SUCH_KEY", 0)), "a key the client does not know");
        Assertions.assertNull(KeyStrokeUtils.toHotkey(KeyStroke.of("UNKNOWN", 0)));
    }

    @Test
    void a_character_key_stroke_becomes_a_hotkey_of_the_typed_character_and_back() {
        KeyStroke stroke = KeyStroke.ofCharacter('q', KeyStroke.ALT);
        Hotkey hotkey = KeyStrokeUtils.toHotkey(stroke);

        Assertions.assertNotNull(hotkey);
        Assertions.assertEquals(Hotkey.ofCharacter('q', KeyModifier.ALT.getMask()), hotkey);
        Assertions.assertTrue(hotkey.isKeyOf(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.A, 'q', KeyModifier.ALT.getMask())),
                              "the key that types q on an AZERTY layout");
        Assertions.assertEquals(stroke, KeyStrokeUtils.toKeyStroke(hotkey));
        Assertions.assertEquals(KeyStroke.of("Q", 0), KeyStrokeUtils.toKeyStroke(Hotkey.of(Key.Q, KeyModifier.CAPS_LOCK.getMask())),
                                "a key stroke holds no lock key");
    }

    @Test
    void find_hotkey_should_read_the_binding_of_an_action() {
        KeyBindings bindings = KeyBindings.of(Map.of("train", KeyStroke.ofCharacter('t', 0)));

        Assertions.assertEquals(Hotkey.ofCharacter('t', 0), KeyStrokeUtils.findHotkey(bindings, "train"));
        Assertions.assertNull(KeyStrokeUtils.findHotkey(bindings, "build"));
    }
}
