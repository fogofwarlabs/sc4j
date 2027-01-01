package org.fogofwarlabs.sc4j.engine.client.input;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the letter, digit, keypad digit and function key numbering of the engine keys, the characters they type on a US layout and their codes.
 */
final class KeyTest {
    private static final int LAST_LETTER_INDEX = 25;
    private static final int LAST_DIGIT = 9;
    private static final int LAST_FUNCTION_NUMBER = 25;

    @Test
    void of_letter_should_name_the_letter_keys_in_either_case_and_reject_other_characters() {
        Assertions.assertEquals(Key.A, Key.ofLetter('a'));
        Assertions.assertEquals(Key.Z, Key.ofLetter('Z'));
        Assertions.assertEquals(Key.M, Key.ofLetter('m'));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Key.ofLetter('1'));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Key.ofLetter('é'));
    }

    @Test
    void of_digit_should_name_the_main_keyboard_digits_and_reject_other_values() {
        Assertions.assertEquals(Key.DIGIT_0, Key.ofDigit(0));
        Assertions.assertEquals(Key.DIGIT_9, Key.ofDigit(LAST_DIGIT));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Key.ofDigit(-1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Key.ofDigit(Key.DIGIT_COUNT));
    }

    @Test
    void key_numbering_reads_back_letters_digits_keypad_digits_and_function_numbers() {
        Assertions.assertEquals(0, Key.A.getLetterIndex());
        Assertions.assertEquals(LAST_LETTER_INDEX, Key.Z.getLetterIndex());
        Assertions.assertEquals(-1, Key.DIGIT_1.getLetterIndex());
        Assertions.assertEquals(LAST_DIGIT, Key.DIGIT_9.getDigit());
        Assertions.assertEquals(-1, Key.KEYPAD_9.getDigit());
        Assertions.assertEquals(LAST_DIGIT, Key.KEYPAD_9.getKeypadDigit());
        Assertions.assertEquals(-1, Key.DIGIT_9.getKeypadDigit());
        Assertions.assertEquals(1, Key.F1.getFunctionNumber());
        Assertions.assertEquals(LAST_FUNCTION_NUMBER, Key.F25.getFunctionNumber());
        Assertions.assertEquals(-1, Key.ESCAPE.getFunctionNumber());

        for (Key key : Key.values()) {
            int letter = key.getLetterIndex();
            int digit = key.getDigit();

            if (letter >= 0) {
                Assertions.assertEquals(key, Key.ofLetter((char) ('a' + letter)));
            }

            if (digit >= 0) {
                Assertions.assertEquals(key, Key.ofDigit(digit));
            }
        }
    }

    @Test
    void default_characters_follow_a_us_layout_and_lead_back_to_the_main_keys() {
        Assertions.assertEquals('a', Key.A.getDefaultCharacter());
        Assertions.assertEquals('1', Key.DIGIT_1.getDefaultCharacter());
        Assertions.assertEquals('1', Key.KEYPAD_1.getDefaultCharacter());
        Assertions.assertEquals('/', Key.SLASH.getDefaultCharacter());
        Assertions.assertEquals(0, Key.F1.getDefaultCharacter());
        Assertions.assertEquals(0, Key.LEFT_SHIFT.getDefaultCharacter());
        Assertions.assertEquals(Key.T, Key.findOfCharacter('T'));
        Assertions.assertEquals(Key.DIGIT_1, Key.findOfCharacter('1'), "the main keyboard goes before the keypad");
        Assertions.assertEquals(Key.KEYPAD_ADD, Key.findOfCharacter('+'));
        Assertions.assertNull(Key.findOfCharacter('!'), "no key types it without Shift");
        Assertions.assertNull(Key.findOfCharacter(0));
    }

    @Test
    void find_typed_character_should_apply_the_modifiers() {
        int shift = KeyModifier.SHIFT.getMask();

        Assertions.assertEquals('q', Key.Q.findTypedCharacter(0));
        Assertions.assertEquals('Q', Key.Q.findTypedCharacter(shift));
        Assertions.assertEquals('1', Key.DIGIT_1.findTypedCharacter(shift));
        Assertions.assertEquals(' ', Key.SPACE.findTypedCharacter(0));
        Assertions.assertEquals(0, Key.Q.findTypedCharacter(shift | KeyModifier.CONTROL.getMask()));
        Assertions.assertEquals(0, Key.Q.findTypedCharacter(KeyModifier.ALT.getMask()));
        Assertions.assertEquals(0, Key.ENTER.findTypedCharacter(shift));
    }

    @Test
    void every_key_is_found_by_its_code() {
        for (Key key : Key.values()) {
            Assertions.assertEquals(key == Key.UNKNOWN ? null : key, Key.findOfCode(key.getCode()), key::name);
        }
    }

    @Test
    void find_of_code_should_name_the_keys_as_a_web_browser_does() {
        Assertions.assertEquals(Key.Q, Key.findOfCode("KeyQ"));
        Assertions.assertEquals(Key.DIGIT_1, Key.findOfCode("Digit1"));
        Assertions.assertEquals(Key.KEYPAD_0, Key.findOfCode("Numpad0"));
        Assertions.assertEquals(Key.F5, Key.findOfCode("F5"));
        Assertions.assertEquals(Key.LEFT, Key.findOfCode("ArrowLeft"));
        Assertions.assertEquals(Key.LEFT_SHIFT, Key.findOfCode("ShiftLeft"));
        Assertions.assertEquals(Key.RIGHT_SUPER, Key.findOfCode("MetaRight"));
        Assertions.assertEquals(Key.SPACE, Key.findOfCode("Space"));
        Assertions.assertNull(Key.findOfCode("q"));
        Assertions.assertNull(Key.findOfCode("keyq"));
        Assertions.assertNull(Key.findOfCode(""));
    }

    @Test
    void find_of_name_should_read_the_names_of_an_input_script() {
        for (Key key : Key.values()) {
            Assertions.assertEquals(key == Key.UNKNOWN ? null : key, Key.findOfName(key.name()), key::name);
        }

        Assertions.assertEquals(Key.Q, Key.findOfName("q"));
        Assertions.assertEquals(Key.DIGIT_0, Key.findOfName("0"));
        Assertions.assertEquals(Key.KEYPAD_1, Key.findOfName("kp_1"));
        Assertions.assertNull(Key.findOfName(""));
        Assertions.assertNull(Key.findOfName("KeyQ"));
    }
}
