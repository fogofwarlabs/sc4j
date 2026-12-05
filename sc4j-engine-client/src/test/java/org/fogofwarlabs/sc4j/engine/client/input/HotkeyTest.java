package org.fogofwarlabs.sc4j.engine.client.input;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the hotkeys of a physical key and of a character: their validation, the key events they match, their equality and their names.
 */
final class HotkeyTest {
    private static final int SHIFT = KeyModifier.SHIFT.getMask();
    private static final int CONTROL = KeyModifier.CONTROL.getMask();

    @Test
    void a_physical_hotkey_matches_its_key_on_every_layout() {
        Hotkey hotkey = Hotkey.of(Key.Q, CONTROL);

        Assertions.assertEquals(Key.Q, hotkey.getKey());
        Assertions.assertFalse(hotkey.isCharacter());
        Assertions.assertEquals(Hotkey.NO_CHARACTER, hotkey.getCharacter());
        Assertions.assertEquals(CONTROL, hotkey.getModifiers());
        Assertions.assertTrue(hotkey.isKeyOf(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.Q, 'a', 0)), "the modifiers aside");
        Assertions.assertFalse(hotkey.isKeyOf(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, Key.Q, 0)));
        Assertions.assertFalse(hotkey.isKeyOf(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.A, 'q', 0)));
        Assertions.assertEquals(Key.Q, hotkey.findDefaultKey());
        Assertions.assertThrows(IllegalArgumentException.class, () -> Hotkey.of(Key.UNKNOWN));
    }

    @Test
    void a_character_hotkey_matches_the_key_that_types_its_character() {
        Hotkey hotkey = Hotkey.ofCharacter('q', 0);

        Assertions.assertTrue(hotkey.isCharacter());
        Assertions.assertEquals(Key.UNKNOWN, hotkey.getKey());
        Assertions.assertTrue(hotkey.isKeyOf(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.A, 'q', 0)), "an AZERTY layout");
        Assertions.assertTrue(hotkey.isKeyOf(InputEvent.createKey(InputEvent.Type.KEY_REPEATED, Key.Q, 'Q', SHIFT)), "either case");
        Assertions.assertFalse(hotkey.isKeyOf(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.Q, 'a', 0)));
        Assertions.assertFalse(hotkey.isKeyOf(InputEvent.createCharacterTyped('q')), "a typed character is no key press");
        Assertions.assertEquals(Key.Q, hotkey.findDefaultKey());
        Assertions.assertThrows(IllegalArgumentException.class, () -> Hotkey.ofCharacter('\n', 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Hotkey.ofCharacter(0xD800, 0));
    }

    @Test
    void equality_and_names_follow_the_key_or_folded_character_and_the_modifiers() {
        Assertions.assertEquals(Hotkey.ofCharacter('q', SHIFT), Hotkey.ofCharacter('Q', SHIFT));
        Assertions.assertEquals(Hotkey.ofCharacter('q', SHIFT).hashCode(), Hotkey.ofCharacter('Q', SHIFT).hashCode());
        Assertions.assertNotEquals(Hotkey.ofCharacter('q', 0), Hotkey.of(Key.Q));
        Assertions.assertNotEquals(Hotkey.of(Key.Q), Hotkey.of(Key.Q, SHIFT));
        Assertions.assertEquals(Hotkey.of(Key.Q, SHIFT), Hotkey.of(Key.Q).withModifiers(SHIFT));
        Assertions.assertEquals("SHIFT+CONTROL+Q", Hotkey.of(Key.Q, SHIFT | CONTROL).toString());
        Assertions.assertEquals("'q'", Hotkey.ofCharacter('q', 0).toString());
    }
}
