package org.fogofwarlabs.sc4j.engine.client.console;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextClipboardFixture;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the command line takes typed input only while open, edits the line with keys and clipboard, and passes a submitted non-blank line to
 * its receiver.
 */
final class CommandLineTest {
    private static final int LIMIT = 8;

    private static boolean press(@NotNull CommandLine line, @NotNull Key key) {
        return press(line, key, 0);
    }

    private static boolean press(@NotNull CommandLine line, @NotNull Key key, int modifiers) {
        return line.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, modifiers));
    }

    private static void type(@NotNull CommandLine line, @NotNull String text) {
        text.codePoints().forEach(codePoint -> line.handleInput(InputEvent.createCharacterTyped(codePoint)));
    }

    @Test
    void submit_should_pass_a_non_blank_line_to_the_receiver_and_close() {
        List<String> submitted = new ArrayList<>();
        CommandLine line = new CommandLine(submitted::add, LIMIT, new TextClipboardFixture(null));

        Assertions.assertFalse(line.handleInput(InputEvent.createCharacterTyped('x')), "a closed line takes nothing");

        line.open();
        type(line, "hi");

        Assertions.assertEquals("hi", line.getEditor().getText());
        Assertions.assertTrue(press(line, Key.ENTER));
        Assertions.assertFalse(line.isOpen());
        Assertions.assertEquals("", line.getEditor().getText());

        line.open();
        line.handleInput(InputEvent.createCharacterTyped(' '));
        line.submit();
        line.open();
        line.handleInput(InputEvent.createCharacterTyped('x'));
        press(line, Key.ESCAPE);

        Assertions.assertEquals(List.of("hi"), submitted, "a blank or closed line is not submitted");
    }

    @Test
    void handle_input_should_edit_the_line_at_its_caret_and_with_the_clipboard() {
        TextClipboardFixture clipboard = new TextClipboardFixture(null);
        CommandLine line = new CommandLine(submitted -> {
        }, LIMIT, clipboard);

        line.open();
        type(line, "ello");
        press(line, Key.HOME);
        type(line, "h");
        press(line, Key.RIGHT, KeyModifier.SHIFT.getMask());
        press(line, Key.C, KeyModifier.CONTROL.getMask());

        Assertions.assertEquals("hello", line.getEditor().getText());
        Assertions.assertEquals("e", clipboard.read());

        clipboard.write("0123456789");
        press(line, Key.END);

        Assertions.assertTrue(press(line, Key.V, KeyModifier.CONTROL.getMask()));
        Assertions.assertEquals("hello012", line.getEditor().getText(), "a paste stops at the length limit");
        Assertions.assertFalse(press(line, Key.F1));
    }
}
