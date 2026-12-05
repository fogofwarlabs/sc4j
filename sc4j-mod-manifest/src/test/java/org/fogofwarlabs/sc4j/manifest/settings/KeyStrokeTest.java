package org.fogofwarlabs.sc4j.manifest.settings;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the text form of a key stroke: modifiers in any order and case on reading, in mask order on writing, quoted characters of any script,
 * and the refused texts.
 */
final class KeyStrokeTest {
    private static final int HANGUL_BIEUP = 0x3142;
    private static final int GRINNING_FACE = 0x1F600;
    private static final int HIGH_SURROGATE = 0xD800;

    @Test
    void parse_should_read_the_modifiers_in_any_order_and_write_them_in_mask_order() {
        KeyStroke stroke = KeyStroke.parse("Alt+shift+F10");

        Assertions.assertNotNull(stroke);
        Assertions.assertEquals("F10", stroke.findKeyName());
        Assertions.assertFalse(stroke.isCharacter());
        Assertions.assertEquals(KeyStroke.SHIFT | KeyStroke.ALT, stroke.getModifiers());
        Assertions.assertEquals("shift+alt+F10", stroke.toString());
        Assertions.assertEquals(stroke, KeyStroke.parse(stroke.toString()));
        Assertions.assertEquals(KeyStroke.of("DIGIT_1", 0), KeyStroke.parse("DIGIT_1"));
    }

    @Test
    void parse_should_read_a_quoted_character_of_any_script_and_write_it_back() {
        KeyStroke hangul = KeyStroke.parse("shift+'" + Character.toString(HANGUL_BIEUP) + "'");
        KeyStroke emoji = KeyStroke.ofCharacter(GRINNING_FACE, 0);

        Assertions.assertNotNull(hangul);
        Assertions.assertTrue(hangul.isCharacter());
        Assertions.assertNull(hangul.findKeyName());
        Assertions.assertEquals(HANGUL_BIEUP, hangul.getCharacter());
        Assertions.assertEquals(KeyStroke.SHIFT, hangul.getModifiers());
        Assertions.assertEquals(KeyStroke.ofCharacter('+', KeyStroke.CONTROL), KeyStroke.parse("control+'+'"));
        Assertions.assertEquals(KeyStroke.ofCharacter('\'', 0), KeyStroke.parse("'''"));
        Assertions.assertEquals("control+'+'", KeyStroke.ofCharacter('+', KeyStroke.CONTROL).toString());
        Assertions.assertEquals(emoji, KeyStroke.parse(emoji.toString()));
        Assertions.assertNotEquals(KeyStroke.of("A", 0), KeyStroke.ofCharacter('A', 0), "a named key is not the key of a character");
    }

    @Test
    void parse_should_refuse_a_text_that_is_no_key_stroke() {
        Assertions.assertNull(KeyStroke.parse(""));
        Assertions.assertNull(KeyStroke.parse("control+"));
        Assertions.assertNull(KeyStroke.parse("control+control+A"));
        Assertions.assertNull(KeyStroke.parse("hyper+A"));
        Assertions.assertNull(KeyStroke.parse("control+a"));
        Assertions.assertNull(KeyStroke.parse("''"));
        Assertions.assertNull(KeyStroke.parse("'ab'"));
        Assertions.assertNull(KeyStroke.parse("control'a'"));
        Assertions.assertNull(KeyStroke.parse("+'a'"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> KeyStroke.of("A", 1 << 4));
        Assertions.assertThrows(IllegalArgumentException.class, () -> KeyStroke.ofCharacter('\n', 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> KeyStroke.ofCharacter(HIGH_SURROGATE, 0));
    }
}
