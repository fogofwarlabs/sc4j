package org.fogofwarlabs.sc4j.engine.client.console;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the command line takes typed input only while open and hands a submitted non-blank line to its receiver.
 */
final class CommandLineTest {
    private static boolean press(@NotNull CommandLine line, @NotNull Key key) {
        return line.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, 0));
    }

    @Test
    void submit_should_hand_a_non_blank_line_to_the_receiver_and_close() {
        List<String> submitted = new ArrayList<>();
        CommandLine line = new CommandLine(submitted::add);

        Assertions.assertFalse(line.handleInput(InputEvent.createCharacterTyped('x')), "a closed line takes nothing");

        line.open();
        line.handleInput(InputEvent.createCharacterTyped('h'));
        line.handleInput(InputEvent.createCharacterTyped('i'));

        Assertions.assertEquals("hi", line.getText());
        Assertions.assertTrue(press(line, Key.ENTER));
        Assertions.assertFalse(line.isOpen());
        Assertions.assertEquals("", line.getText());

        line.open();
        line.handleInput(InputEvent.createCharacterTyped(' '));
        line.submit();
        line.open();
        line.handleInput(InputEvent.createCharacterTyped('x'));
        press(line, Key.ESCAPE);

        Assertions.assertEquals(List.of("hi"), submitted, "a blank or closed line is not submitted");
    }
}
