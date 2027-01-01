package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.FixedFontFixture;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextClipboardFixture;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a text input moves over, deletes and counts whole code points outside the Basic Multilingual Plane, edits with the pointer, Shift and
 * the clipboard of its layer, and scrolls to its cursor.
 */
final class TextInputTest {
    private static final int LIMIT = 3;
    private static final int LONG_LIMIT = 40;

    private static final int CHARACTER_WIDTH = 10;
    private static final int LINE_HEIGHT = 12;
    private static final float INSET = 4;
    private static final int SHOWN_CHARACTERS = 5;
    private static final int WIDE_CHARACTERS = 20;
    private static final int CANVAS_SIZE = 300;

    /**
     * A character outside the Basic Multilingual Plane: two UTF-16 units, one code point.
     */
    private static final @NotNull String SUPPLEMENTARY = "😀";

    /**
     * Holds a focused text input in a layer of a stack with a clipboard and the texts it reported.
     */
    private static final class Field {
        /**
         * Finds the pointer position at a character boundary, counted from the first shown character.
         */
        private static float toX(int boundary) {
            return INSET + boundary * CHARACTER_WIDTH + 1;
        }


        private final @NotNull TextInput input;
        private final @NotNull TextClipboardFixture clipboard;
        private final @NotNull UiLayerStack stack;
        private final @NotNull List<@NotNull String> reported;

        private Field(int shownCharacters, @NotNull String text) {
            Theme theme = new Theme.Builder().set(Widget.FONT, new FixedFontFixture(CHARACTER_WIDTH, LINE_HEIGHT)).set(TextInput.TEXT_INSET, INSET).build();
            UiLayer layer = new UiLayer("field", theme, true);
            float width = shownCharacters * CHARACTER_WIDTH + 2 * INSET + FieldSkinUtils.CARET_WIDTH;

            this.input     = new TextInput(LONG_LIMIT);
            this.clipboard = new TextClipboardFixture(null);
            this.stack     = new UiLayerStack(this.clipboard);
            this.reported  = new ArrayList<>();

            this.input.setText(text);
            this.input.setBounds(0, 0, width, LINE_HEIGHT);
            layer.setBounds(0, 0, width, LINE_HEIGHT);
            layer.add(this.input);
            layer.setFocused(this.input);
            layer.getController().bind(this.input).onChanged(changed -> this.reported.add(changed.getText()));
            this.stack.push(layer);
        }

        private @NotNull String getSelected() {
            return this.input.getText().substring(this.input.getSelectionStart(), this.input.getSelectionEnd());
        }


        private void press(int boundary, int modifiers, boolean doublePress) {
            this.stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, modifiers, toX(boundary), 1, doublePress));
        }

        private void drag(int boundary) {
            this.stack.handleInput(InputEvent.createPointerMoved(toX(boundary), 1));
        }

        private void release(int boundary) {
            this.stack.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, toX(boundary), 1));
        }

        private void pressKey(@NotNull Key key, @NotNull KeyModifier @NotNull ... modifiers) {
            int mask = 0;

            for (KeyModifier modifier : modifiers) {
                mask |= modifier.getMask();
            }

            this.stack.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, mask));
        }

        private void draw() {
            ImageCanvas canvas = new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE);

            canvas.begin(CANVAS_SIZE, CANVAS_SIZE);
            this.stack.draw(canvas);
            canvas.end();
        }
    }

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

    @Test
    void a_press_places_the_cursor_and_a_drag_or_shift_extends_the_selection() {
        Field field = new Field(WIDE_CHARACTERS, "hello big world");

        field.press(2, 0, false);

        Assertions.assertEquals(2, field.input.getCursor());
        Assertions.assertEquals("", field.getSelected());

        field.drag(5);
        field.release(5);
        field.drag(9);

        Assertions.assertEquals("llo", field.getSelected(), "the drag selects until the release");

        field.press(9, KeyModifier.SHIFT.getMask(), false);
        field.release(9);

        Assertions.assertEquals("llo big", field.getSelected(), "a press with Shift keeps the start of the selection");

        field.pressKey(Key.LEFT, KeyModifier.SHIFT);

        Assertions.assertEquals("llo bi", field.getSelected());

        field.stack.handleInput(InputEvent.createCharacterTyped('y'));

        Assertions.assertEquals("heyg world", field.input.getText(), "a typed character replaces the selection");
        Assertions.assertEquals(List.of("heyg world"), field.reported, "only the edit is reported");
    }

    @Test
    void a_double_press_selects_the_word_and_its_drag_keeps_it() {
        Field field = new Field(WIDE_CHARACTERS, "hello big world");

        field.press(7, 0, true);

        Assertions.assertEquals("big", field.getSelected());

        field.drag(8);
        field.release(8);

        Assertions.assertEquals("big", field.getSelected());
    }

    @Test
    void the_edit_operations_use_the_clipboard_of_the_stack() {
        Field field = new Field(WIDE_CHARACTERS, "gg");

        field.pressKey(Key.A, KeyModifier.CONTROL);
        field.pressKey(Key.X, KeyModifier.CONTROL);

        Assertions.assertEquals("gg", field.clipboard.read());
        Assertions.assertEquals("", field.input.getText());

        field.pressKey(Key.V, KeyModifier.CONTROL);
        field.pressKey(Key.V, KeyModifier.CONTROL);
        field.pressKey(Key.Z, KeyModifier.CONTROL);

        Assertions.assertEquals("gg", field.input.getText());
        Assertions.assertEquals(List.of("", "gg", "gggg", "gg"), field.reported);
    }

    @Test
    void a_text_wider_than_the_field_scrolls_to_the_cursor() {
        Field field = new Field(SHOWN_CHARACTERS, "0123456789");

        field.draw();

        Assertions.assertEquals(5, field.input.getScroll(), "the end shows");

        field.press(1, 0, false);
        field.release(1);

        Assertions.assertEquals(6, field.input.getCursor(), "a press counts from the first shown character");

        field.draw();

        Assertions.assertEquals(5, field.input.getScroll(), "a cursor that shows moves nothing");

        field.pressKey(Key.HOME);
        field.draw();

        Assertions.assertEquals(0, field.input.getScroll());

        field.pressKey(Key.END);
        field.draw();
        field.pressKey(Key.BACKSPACE);
        field.draw();

        Assertions.assertEquals(4, field.input.getScroll(), "the shorter text fills the field");
    }

    @Test
    void a_drag_past_either_edge_selects_the_hidden_characters_and_scrolls() {
        Field field = new Field(SHOWN_CHARACTERS, "0123456789");

        field.draw();
        field.press(2, 0, false);
        field.drag(-2);
        field.draw();

        Assertions.assertEquals("3456", field.getSelected());
        Assertions.assertEquals(3, field.input.getScroll());

        field.drag(-2);
        field.draw();

        Assertions.assertEquals("123456", field.getSelected(), "each move of the pointer goes on from the scrolled text");
        Assertions.assertEquals(1, field.input.getScroll());

        field.drag(-9);
        field.draw();

        Assertions.assertEquals("0123456", field.getSelected());
        Assertions.assertEquals(0, field.input.getScroll());

        field.drag(SHOWN_CHARACTERS + 4);
        field.draw();

        Assertions.assertEquals("78", field.getSelected());
        Assertions.assertEquals(4, field.input.getScroll());
    }
}
