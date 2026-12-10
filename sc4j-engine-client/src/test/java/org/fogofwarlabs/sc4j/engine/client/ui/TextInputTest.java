package org.fogofwarlabs.sc4j.engine.client.ui;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that a text input moves over, deletes and counts whole code points outside the Basic Multilingual Plane.
 */
final class TextInputTest {
    private static final int LIMIT = 3;

    /**
     * A character outside the Basic Multilingual Plane: two UTF-16 units, one code point.
     */
    private static final @NotNull String SUPPLEMENTARY = "😀";

    @Test
    void backspace_and_cursor_keys_step_over_surrogate_pairs() {
        TextInput input = new TextInput(LIMIT);

        input.handleCharacter('a');
        input.handleCharacter(SUPPLEMENTARY.codePointAt(0));

        Assertions.assertEquals(3, input.getCursor());
        Assertions.assertTrue(input.handleKey(UiKey.LEFT));
        Assertions.assertEquals(1, input.getCursor());
        Assertions.assertTrue(input.handleKey(UiKey.RIGHT));
        Assertions.assertEquals(3, input.getCursor());
        Assertions.assertTrue(input.handleKey(UiKey.BACKSPACE));
        Assertions.assertEquals("a", input.getText());

        input.setText(SUPPLEMENTARY + "b");
        input.handleKey(UiKey.HOME);

        Assertions.assertTrue(input.handleKey(UiKey.DELETE));
        Assertions.assertEquals("b", input.getText());
    }

    @Test
    void maximum_length_counts_code_points() {
        TextInput input = new TextInput(LIMIT);

        for (int index = 0; index <= LIMIT; index++) {
            Assertions.assertTrue(input.handleCharacter(SUPPLEMENTARY.codePointAt(0)));
        }

        Assertions.assertEquals(SUPPLEMENTARY.repeat(LIMIT), input.getText());
        Assertions.assertFalse(input.handleCharacter('\n'));
        Assertions.assertFalse(input.handleKey(UiKey.ENTER));
    }
}
