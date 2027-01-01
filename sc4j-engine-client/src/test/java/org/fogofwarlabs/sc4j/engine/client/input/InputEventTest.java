package org.fogofwarlabs.sc4j.engine.client.input;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the input event factories, their neutral values and the modifier masks.
 */
final class InputEventTest {
    private static final float POINTER_X = 12.5f;
    private static final float POINTER_Y = 7.25f;
    private static final double WHEEL_OFFSET = -2;
    private static final int CODE_POINT = 0xAC00;

    @Test
    void create_key_should_hold_key_and_modifiers_and_reject_other_types() {
        int modifiers = KeyModifier.SHIFT.getMask() | KeyModifier.ALT.getMask();
        InputEvent event = InputEvent.createKey(InputEvent.Type.KEY_REPEATED, Key.F5, modifiers);

        Assertions.assertEquals(InputEvent.Type.KEY_REPEATED, event.getType());
        Assertions.assertEquals(Key.F5, event.getKey());
        Assertions.assertTrue(event.isKeyEvent());
        Assertions.assertTrue(event.isKeyDown());
        Assertions.assertTrue(event.isModifierDown(KeyModifier.SHIFT));
        Assertions.assertTrue(event.isModifierDown(KeyModifier.ALT));
        Assertions.assertFalse(event.isModifierDown(KeyModifier.CONTROL));
        Assertions.assertNull(event.findButton());
        Assertions.assertFalse(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, Key.F5, 0).isKeyDown());
        Assertions.assertThrows(IllegalArgumentException.class, () -> InputEvent.createKey(InputEvent.Type.POINTER_MOVED, Key.F5, 0));
    }

    @Test
    void pointer_character_and_wheel_events_hold_their_values_and_neutral_others() {
        InputEvent character = InputEvent.createCharacterTyped(CODE_POINT);
        InputEvent press = InputEvent.createButtonPressed(PointerButton.RIGHT, KeyModifier.CONTROL.getMask(), POINTER_X, POINTER_Y, true);
        InputEvent wheel = InputEvent.createWheelScrolled(0, WHEEL_OFFSET, POINTER_X, POINTER_Y);

        Assertions.assertEquals(CODE_POINT, character.getCodePoint());
        Assertions.assertEquals(Key.UNKNOWN, character.getKey());
        Assertions.assertFalse(character.isKeyEvent());
        Assertions.assertEquals(PointerButton.RIGHT, press.findButton());
        Assertions.assertEquals(POINTER_X, press.getX());
        Assertions.assertEquals(POINTER_Y, press.getY());
        Assertions.assertTrue(press.isDoublePress());
        Assertions.assertTrue(press.isModifierDown(KeyModifier.CONTROL));
        Assertions.assertFalse(InputEvent.createButtonReleased(PointerButton.RIGHT, 0, POINTER_X, POINTER_Y).isDoublePress());
        Assertions.assertEquals(WHEEL_OFFSET, wheel.getVerticalOffset());
        Assertions.assertEquals(0, wheel.getHorizontalOffset());
        Assertions.assertEquals(POINTER_X, InputEvent.createPointerMoved(POINTER_X, POINTER_Y).getX());
    }

    @Test
    void create_at_should_copy_the_event_at_another_position() {
        InputEvent press = InputEvent.createButtonPressed(PointerButton.LEFT, KeyModifier.SHIFT.getMask(), POINTER_X, POINTER_Y, true);
        InputEvent moved = press.createAt(POINTER_Y, POINTER_X);

        Assertions.assertTrue(press.isPointerEvent());
        Assertions.assertFalse(InputEvent.createCharacterTyped(CODE_POINT).isPointerEvent());
        Assertions.assertEquals(InputEvent.Type.BUTTON_PRESSED, moved.getType());
        Assertions.assertEquals(PointerButton.LEFT, moved.findButton());
        Assertions.assertTrue(moved.isModifierDown(KeyModifier.SHIFT));
        Assertions.assertTrue(moved.isDoublePress());
        Assertions.assertEquals(POINTER_Y, moved.getX());
        Assertions.assertEquals(POINTER_X, moved.getY());
    }

    @Test
    void key_events_carry_the_character_of_their_key() {
        InputEvent plain = InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.Q, 0);
        InputEvent layout = InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.Q, 'a', 0);

        Assertions.assertEquals('q', plain.getKeyCharacter());
        Assertions.assertEquals('a', layout.getKeyCharacter());
        Assertions.assertEquals(0, InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.F5, 0).getKeyCharacter());
        Assertions.assertEquals('a', layout.createAt(POINTER_X, POINTER_Y).getKeyCharacter());
        Assertions.assertEquals(0, InputEvent.createCharacterTyped(CODE_POINT).getKeyCharacter());
    }

    @Test
    void composition_events_hold_their_composition_or_text_and_have_no_position() {
        TextComposition composition = new TextComposition("\uD55C", 0, 1, 1);
        InputEvent changed = InputEvent.createCompositionChanged(composition);
        InputEvent committed = InputEvent.createCompositionCommitted("\uD55C\uAE00");
        InputEvent cancelled = InputEvent.createCompositionCancelled();

        Assertions.assertSame(composition, changed.findComposition());
        Assertions.assertEquals("", changed.getText());
        Assertions.assertNull(committed.findComposition());
        Assertions.assertEquals("\uD55C\uAE00", committed.getText());
        Assertions.assertEquals(InputEvent.Type.COMPOSITION_CANCELLED, cancelled.getType());

        for (InputEvent event : List.of(changed, committed, cancelled)) {
            Assertions.assertTrue(event.isCompositionEvent());
            Assertions.assertFalse(event.hasPosition());
            Assertions.assertFalse(event.isKeyEvent());
            Assertions.assertEquals(Key.UNKNOWN, event.getKey());
        }

        Assertions.assertFalse(InputEvent.createCharacterTyped(CODE_POINT).isCompositionEvent());
    }

    @Test
    void file_drop_events_hold_a_copy_of_the_files_and_folders_at_the_pointer() {
        List<LocalFile> files = new ArrayList<>(List.of(LocalFile.of(Path.of("first.rep")), LocalFile.of(Path.of("second.rep"))));
        List<LocalFolder> folders = new ArrayList<>(List.of(LocalFolder.of(Path.of("maps"))));
        List<LocalFile> droppedFiles = List.copyOf(files);
        List<LocalFolder> droppedFolders = List.copyOf(folders);
        InputEvent dropped = InputEvent.createFilesDropped(files, folders, POINTER_X, POINTER_Y);
        InputEvent moved = dropped.createAt(POINTER_Y, POINTER_X);

        files.clear();
        folders.clear();

        Assertions.assertEquals(InputEvent.Type.FILES_DROPPED, dropped.getType());
        Assertions.assertEquals(droppedFiles, dropped.getFiles());
        Assertions.assertEquals(droppedFolders, dropped.getFolders());
        Assertions.assertEquals(POINTER_X, dropped.getX());
        Assertions.assertTrue(dropped.hasPosition());
        Assertions.assertFalse(dropped.isPointerEvent());
        Assertions.assertEquals(droppedFiles, moved.getFiles());
        Assertions.assertEquals(droppedFolders, moved.getFolders());
        Assertions.assertEquals(POINTER_Y, moved.getX());
        Assertions.assertThrows(UnsupportedOperationException.class, () -> dropped.getFiles().clear());
        Assertions.assertThrows(UnsupportedOperationException.class, () -> dropped.getFolders().clear());
        Assertions.assertTrue(InputEvent.createPointerMoved(POINTER_X, POINTER_Y).getFiles().isEmpty());
        Assertions.assertTrue(InputEvent.createPointerMoved(POINTER_X, POINTER_Y).getFolders().isEmpty());
    }

    @Test
    void a_file_drop_holds_at_least_one_file_or_folder() {
        InputEvent dropped = InputEvent.createFilesDropped(List.of(), List.of(LocalFolder.of(Path.of("maps"))), POINTER_X, POINTER_Y);

        Assertions.assertTrue(dropped.getFiles().isEmpty());
        Assertions.assertEquals(1, dropped.getFolders().size());
        Assertions.assertThrows(IllegalArgumentException.class, () -> InputEvent.createFilesDropped(List.of(), List.of(), POINTER_X, POINTER_Y));
    }

    @Test
    void modifier_masks_follow_the_declaration_order() {
        int all = 0;

        for (KeyModifier modifier : KeyModifier.values()) {
            Assertions.assertEquals(1 << modifier.ordinal(), modifier.getMask());
            Assertions.assertTrue(modifier.isIn(KeyModifier.ALL_MASK));

            all |= modifier.getMask();
        }

        Assertions.assertEquals(KeyModifier.ALL_MASK, all);
    }
}
