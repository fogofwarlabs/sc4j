package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests how a layer routes presses, releases, cancels, keys and characters to its widgets, finds and replaces widgets, and reports draw failures.
 */
final class UiLayerTest {
    private static final int ROW_HEIGHT = 10;

    private static final int OK = 1;
    private static final int CANCEL = 2;
    private static final int CHECK = 3;
    private static final int FIRST_OPTION = 4;
    private static final int SECOND_OPTION = 5;
    private static final int INPUT = 6;
    private static final int LIST = 7;
    private static final int COMBO = 8;
    private static final int SLIDER = 9;
    private static final int PANEL = 10;
    private static final int LABEL = 11;
    private static final int RECORDER = 12;
    private static final int COVER = 13;

    private static final int INPUT_LIMIT = 4;
    private static final @NotNull String SPEED_GROUP = "speed";
    private static final @NotNull String LABEL_NAME = "caption";

    private static final int MARKER_COLOR = 0x283848;
    private static final int LOWER_MARKER = 21;
    private static final int UPPER_MARKER = 22;
    private static final int MARKER_SIZE = 50;
    private static final int CANVAS_SIZE = 32;
    private static final int MARKER_OFFSET = 25;
    private static final int OVERLAP = 30;

    private static final int LAYER_SIZE = 200;
    private static final int RECORDER_SIZE = 40;
    /**
     * How far past its right edge a {@link PressRecorder} takes the pointer while it holds the press.
     */
    private static final int PRESSED_REACH = 20;
    private static final float INSIDE_RECORDER = 10;
    private static final float OFF_RECORDER = 150;

    private static final @NotNull Theme THEME = Theme.builder().set(Widget.FONT, new EmptyFont()).build();

    /**
     * Measures and draws nothing.
     */
    private static final class EmptyFont implements Font {
        @Override
        public int getLineHeight() {
            return ROW_HEIGHT;
        }

        @Override
        public @NotNull TextStyle getDefaultStyle() {
            return TextStyle.DEFAULT;
        }

        @Override
        public float measure(@NotNull CharSequence text, @NotNull TextStyle style) {
            return 0;
        }

        @Override
        public float draw(@NotNull Canvas canvas, @NotNull CharSequence text, float x, float y, int color, @NotNull TextStyle style) {
            return x;
        }
    }

    /**
     * Records the ids of the activated, changed and hovered widgets and the cancels of a layer, bound to every widget of its controller.
     */
    private static final class Recorder {
        private final @NotNull List<Integer> activated;
        private final @NotNull List<Integer> changed;
        private final @NotNull List<Integer> hovered;

        private int cancelled;

        private Recorder(@NotNull UiLayer layer) {
            this.activated = new ArrayList<>();
            this.changed   = new ArrayList<>();
            this.hovered   = new ArrayList<>();

            this.cancelled = 0;

            layer.getController().bindAll()
                 .onActivated(widget -> this.activated.add(widget.getId()))
                 .onChanged(widget -> this.changed.add(widget.getId()))
                 .onHovered(widget -> this.hovered.add(widget.getId()));
            layer.getController().onCancelled(() -> this.cancelled++);
        }
    }

    /**
     * Takes presses and the focus, counts its presses and fails to draw while its image is missing.
     */
    private static final class MarkerControl extends TextWidget {
        private int presses;
        private boolean imageMissing;
        private @Nullable Widget replaced;

        private MarkerControl() {
            super("");

            this.presses      = 0;
            this.imageMissing = false;
            this.replaced     = null;
        }

        @Override
        public boolean isPressable() {
            return true;
        }

        @Override
        public boolean isFocusable() {
            return true;
        }

        @Override
        protected boolean onPressed(float x, float y) {
            this.presses++;

            return false;
        }

        @Override
        protected void onReplacing(@NotNull Widget replaced) {
            this.replaced = replaced;
        }

        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
            if (this.imageMissing) {
                throw WidgetDrawException.create(new IOException("missing"), "Marker {0} has no image.", this.getId());
            }

            canvas.fillRectangle(x, y, MARKER_SIZE, MARKER_SIZE, MARKER_COLOR);
        }
    }

    /**
     * Sends a press to the first widget at the pointer (the lowest) and never moves the focus on a press.
     */
    private static final class FirstMatchLayer extends UiLayer {
        private FirstMatchLayer() {
            super("markers", THEME, false);
        }

        @Override
        public @Nullable Widget findWidgetAt(float x, float y) {
            for (Widget control : this.getAllWidgets()) {
                if (control.isInteractive() && control.contains(x - control.getLeft(), y - control.getTop())) {
                    return control;
                }
            }

            return null;
        }

        @Override
        protected boolean isFocusedOnPress(@NotNull Widget control) {
            return false;
        }
    }

    /**
     * Takes presses, notes the presses, releases and cancels it hears, and takes the pointer {@link #PRESSED_REACH} past its right edge while
     * it holds the press.
     */
    private static final class PressRecorder extends Widget {
        private final @NotNull List<@NotNull String> events;

        private PressRecorder() {
            this.events = new ArrayList<>();
        }

        @Override
        public boolean isPressable() {
            return true;
        }

        @Override
        public boolean contains(float x, float y) {
            float reach = this.isPressed() ? PRESSED_REACH : 0;

            return x >= 0 && y >= 0 && x < this.getWidth() + reach && y < this.getHeight();
        }

        @Override
        protected boolean onPressed(float x, float y) {
            this.events.add("pressed");

            return false;
        }

        @Override
        protected boolean onReleased(float x, float y, boolean inside) {
            String held = this.isPressed() ? " while held" : "";

            this.events.add((inside ? "released on" : "released off") + held);

            return true;
        }

        @Override
        protected void onPressCanceled() {
            this.events.add(this.isPressed() ? "canceled while held" : "canceled");
        }

        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        }
    }

    /**
     * Takes every press on it and acts on none.
     */
    private static final class Cover extends Widget {
        @Override
        public boolean isSolid() {
            return true;
        }

        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        }
    }

    private static <W extends Widget> @NotNull W place(@NotNull W widget, int id, int x, int y, int width, int height) {
        widget.setId(id);
        widget.setBounds(x, y, width, height);

        if (widget instanceof TextWidget textWidget) {
            textWidget.setText("text");
        }

        return widget;
    }

    private static void addMarkers(@NotNull UiLayer layer) {
        layer.setBounds(0, 0, LAYER_SIZE, LAYER_SIZE);
        layer.add(place(new MarkerControl(), LOWER_MARKER, 0, 0, MARKER_SIZE, MARKER_SIZE));
        layer.add(place(new MarkerControl(), UPPER_MARKER, MARKER_OFFSET, MARKER_OFFSET, MARKER_SIZE, MARKER_SIZE));
    }

    private static @NotNull UiLayer createMarkers() {
        UiLayer layer = new UiLayer("markers", THEME, false);

        addMarkers(layer);

        return layer;
    }

    private static @NotNull PressRecorder addRecorder(@NotNull UiLayer layer) {
        PressRecorder recorder = place(new PressRecorder(), RECORDER, 0, 0, RECORDER_SIZE, RECORDER_SIZE);

        layer.setBounds(0, 0, LAYER_SIZE, LAYER_SIZE);
        layer.add(recorder);

        return recorder;
    }

    /**
     * Creates a {@link UiLayer} instance of 200 by 200 at 10, 20: buttons OK (default, hotkey o) and Cancel (cancel), a check box, two option
     * buttons of one group, a text input of at most 4 characters, a list, a combo box and a slider, and a label named {@value #LABEL_NAME} in a
     * panel.
     *
     * @param modal {@code true} for a modal layer
     * @return the created {@link UiLayer} instance
     */
    private static @NotNull UiLayer createDialog(boolean modal) {
        UiLayer layer = new UiLayer("test", THEME, modal);
        Button ok = place(new Button(""), OK, 0, 0, 50, 20);
        Button cancel = place(new Button(""), CANCEL, 60, 0, 50, 20);
        CheckBox firstOption = place(new CheckBox("", true), FIRST_OPTION, 0, 50, 50, 10);
        CheckBox secondOption = place(new CheckBox("", true), SECOND_OPTION, 0, 70, 50, 10);
        Panel panel = place(new Panel(), PANEL, 150, 150, 40, 40);
        Label label = place(new Label(""), LABEL, 5, 5, 20, 10);

        ok.setDefault(true);
        ok.setHotkey(Key.O);
        cancel.setCancel(true);
        firstOption.setGroup(SPEED_GROUP);
        secondOption.setGroup(SPEED_GROUP);
        label.setName(LABEL_NAME);
        panel.add(label);

        layer.setBounds(10, 20, LAYER_SIZE, LAYER_SIZE);
        layer.add(ok);
        layer.add(cancel);
        layer.add(place(new CheckBox("", false), CHECK, 0, 30, 50, 10));
        layer.add(firstOption);
        layer.add(secondOption);
        layer.add(place(new TextInput(INPUT_LIMIT), INPUT, 0, 90, 80, 12));
        layer.add(place(new ListBox(), LIST, 100, 30, 50, 20));
        layer.add(place(new ComboBox(), COMBO, 100, 60, 50, 10));
        layer.add(place(new ScrollBar(), SLIDER, 0, 120, 100, 10));
        layer.add(panel);

        return layer;
    }

    private static @NotNull Widget requireControl(@NotNull UiLayer dialog, int id) {
        Widget control = dialog.findWidget(id);

        Assertions.assertNotNull(control);

        return control;
    }

    private static @Nullable Integer click(@NotNull UiLayer dialog, float x, float y) {
        dialog.pressAt(x, y);

        Widget widget = dialog.release(x, y);

        return widget == null ? null : widget.getId();
    }

    @Test
    void release_should_activate_the_pressed_control_only_when_the_pointer_stays_on_it() {
        UiLayer dialog = createDialog(false);
        Recorder listener = new Recorder(dialog);

        Assertions.assertEquals(OK, click(dialog, 5, 5));

        dialog.pressAt(5, 5);

        Assertions.assertTrue(dialog.hasPressedWidget());
        Assertions.assertNull(dialog.release(70, 5));
        Assertions.assertFalse(dialog.hasPressedWidget());
        Assertions.assertNull(click(dialog, 190, 5));
        Assertions.assertEquals(List.of(OK), listener.activated);
    }

    @Test
    void check_boxes_toggle_and_option_buttons_clear_their_group() {
        UiLayer dialog = createDialog(false);
        CheckBox check = (CheckBox) requireControl(dialog, CHECK);
        CheckBox first = (CheckBox) requireControl(dialog, FIRST_OPTION);
        CheckBox second = (CheckBox) requireControl(dialog, SECOND_OPTION);

        click(dialog, 5, 35);

        Assertions.assertTrue(check.isChecked());

        click(dialog, 5, 35);

        Assertions.assertFalse(check.isChecked());

        click(dialog, 5, 55);
        click(dialog, 5, 75);

        Assertions.assertFalse(first.isChecked());
        Assertions.assertTrue(second.isChecked());
    }

    @Test
    void keys_move_the_focus_and_activate_default_cancel_and_hotkey_controls() {
        UiLayer dialog = createDialog(false);
        Recorder listener = new Recorder(dialog);

        Assertions.assertTrue(dialog.handleKey(UiKey.TAB));
        Assertions.assertSame(requireControl(dialog, OK), dialog.getFocused());
        Assertions.assertTrue(dialog.handleKey(UiKey.TAB));
        Assertions.assertSame(requireControl(dialog, CANCEL), dialog.getFocused());

        dialog.handleKey(UiKey.ENTER);
        dialog.setFocused(requireControl(dialog, INPUT));
        dialog.handleKey(UiKey.ENTER);
        dialog.handleKey(UiKey.ESCAPE);
        dialog.setFocused(null);
        dialog.handleCharacter('o');

        Assertions.assertEquals(List.of(CANCEL, OK, CANCEL, OK), listener.activated);
        Assertions.assertEquals(0, listener.cancelled);
    }

    @Test
    void handle_key_should_use_escape_only_when_a_cancel_widget_or_a_handler_takes_it() {
        UiLayer dialog = createDialog(false);
        int[] cancels = {0};

        Assertions.assertTrue(dialog.handleKey(UiKey.ESCAPE), "the cancel widget takes it");

        requireControl(dialog, CANCEL).setEnabled(false);
        Assertions.assertFalse(dialog.handleKey(UiKey.ESCAPE), "nothing takes it");

        dialog.getController().onCancelled(() -> cancels[0]++);
        Assertions.assertTrue(dialog.handleKey(UiKey.ESCAPE), "the handler takes it");
        Assertions.assertEquals(1, cancels[0]);
    }

    @Test
    void is_double_press_should_hold_while_the_layer_handles_the_press() {
        UiLayer layer = new UiLayer("presses", THEME, false);
        List<Boolean> doublePresses = new ArrayList<>();
        Widget widget = new Panel() {
            @Override
            public boolean isPressable() {
                return true;
            }

            @Override
            protected boolean onPressed(float x, float y) {
                doublePresses.add(layer.isDoublePress());

                return false;
            }
        };

        layer.setBounds(0, 0, LAYER_SIZE, LAYER_SIZE);
        layer.add(place(widget, RECORDER, 0, 0, RECORDER_SIZE, RECORDER_SIZE));
        layer.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, 1, 1, false));
        layer.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, 1, 1, true));

        Assertions.assertEquals(List.of(false, true), doublePresses);
        Assertions.assertFalse(layer.isDoublePress(), "no event is handled");
    }

    @Test
    void handle_input_should_route_pointer_key_character_and_wheel_events_to_the_controls() {
        UiLayer dialog = createDialog(true);
        Recorder listener = new Recorder(dialog);
        TextInput input = (TextInput) requireControl(dialog, INPUT);

        // The dialog lies at 10, 20: surface positions are relative to the window.
        Assertions.assertTrue(dialog.handleInput(InputEvent.createPointerMoved(15, 25)));
        Assertions.assertSame(requireControl(dialog, OK), dialog.getHovered());
        Assertions.assertTrue(dialog.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, 15, 25, false)));
        Assertions.assertTrue(dialog.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, 15, 25)));
        Assertions.assertFalse(dialog.handleInput(InputEvent.createButtonPressed(PointerButton.RIGHT, 0, 15, 25, false)), "right presses no control");
        Assertions.assertTrue(dialog.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, 300, 300, false)),
                              "a modal dialog takes presses");

        input.setText("");
        dialog.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, 15, 115, false));
        dialog.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, 15, 115));
        dialog.handleInput(InputEvent.createCharacterTyped('a'));
        dialog.handleInput(InputEvent.createCharacterTyped('b'));
        dialog.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.BACKSPACE, 0));
        dialog.handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, Key.BACKSPACE, 0));

        Assertions.assertEquals("a", input.getText());

        dialog.setFocused(null);

        Assertions.assertTrue(dialog.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.KEYPAD_ENTER, 0)));
        Assertions.assertFalse(dialog.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.F1, 0)));
        Assertions.assertFalse(dialog.handleInput(InputEvent.createWheelScrolled(0, 0, 15, 25)));
        Assertions.assertEquals(List.of(OK, OK), listener.activated);
    }

    @Test
    void the_wheel_over_a_widget_that_does_not_use_it_goes_to_the_focused_widget() {
        UiLayer dialog = createDialog(false);
        ScrollBar slider = (ScrollBar) requireControl(dialog, SLIDER);

        dialog.setHovered(requireControl(dialog, OK));

        Assertions.assertFalse(dialog.handleWheel(1), "no widget uses the wheel");

        slider.setRange(0, 10);
        dialog.setFocused(slider);

        Assertions.assertTrue(dialog.handleWheel(1));
        Assertions.assertEquals(1, slider.getValue());
    }

    @Test
    void set_hovered_should_report_each_control_the_pointer_moves_onto_once() {
        UiLayer dialog = createDialog(false);
        Recorder listener = new Recorder(dialog);
        Widget cancel = requireControl(dialog, CANCEL);

        // The dialog lies at 10, 20: OK covers 10..60 and Cancel 70..120 across, both 20..40 down.
        dialog.handleInput(InputEvent.createPointerMoved(15, 25));
        dialog.handleInput(InputEvent.createPointerMoved(20, 30));
        dialog.handleInput(InputEvent.createPointerMoved(75, 25));
        dialog.handleInput(InputEvent.createPointerMoved(65, 25));
        dialog.handleInput(InputEvent.createPointerMoved(75, 25));

        dialog.replaceWidget(cancel, new MarkerControl());

        Assertions.assertEquals(List.of(OK, CANCEL, CANCEL), listener.hovered, "each move onto a control reports it once, a replacement does not");
    }

    @Test
    void text_input_edits_at_the_cursor_within_its_maximum_length() {
        UiLayer dialog = createDialog(false);
        TextInput input = (TextInput) requireControl(dialog, INPUT);

        input.setText("");
        click(dialog, 5, 95);

        for (char character : "abcde".toCharArray()) {
            Assertions.assertTrue(dialog.handleCharacter(character));
        }

        dialog.handleKey(UiKey.LEFT);
        dialog.handleKey(UiKey.BACKSPACE);
        dialog.handleKey(UiKey.HOME);
        dialog.handleCharacter('x');

        Assertions.assertEquals("xabd", input.getText());
        Assertions.assertEquals(1, input.getCursor());
    }

    @Test
    void lists_combo_boxes_and_scroll_bars_select_and_set_values() {
        UiLayer dialog = createDialog(false);
        ListBox list = (ListBox) requireControl(dialog, LIST);
        ComboBox combo = (ComboBox) requireControl(dialog, COMBO);
        ScrollBar slider = (ScrollBar) requireControl(dialog, SLIDER);

        list.setEntries(List.of("a", "b", "c"));

        Assertions.assertNull(click(dialog, 105, 45), "a press selects a row and activates nothing");
        Assertions.assertEquals(1, list.getSelection());

        dialog.handleKey(UiKey.DOWN);

        Assertions.assertEquals(2, list.getSelection());
        Assertions.assertEquals(1, list.getFirstVisibleRow());

        dialog.handleKey(UiKey.PAGE_UP);

        Assertions.assertEquals(0, list.getSelection(), "2 is not past the two visible rows: the first row");

        combo.setEntries(List.of("slow", "fast"));

        Assertions.assertNull(click(dialog, 105, 65));
        Assertions.assertTrue(combo.isOpen());
        Assertions.assertSame(combo, dialog.findWidgetAt(105, 85));
        Assertions.assertEquals(COMBO, click(dialog, 105, 85));
        Assertions.assertEquals(1, combo.getSelection());
        Assertions.assertFalse(combo.isOpen());

        slider.setRange(0, 10);
        slider.setPage(3);

        dialog.pressAt(5, 125);
        dialog.drag(80, 125);

        Widget released = dialog.release(80, 125);

        Assertions.assertNotNull(released);
        Assertions.assertEquals(SLIDER, released.getId());
        Assertions.assertEquals(9, slider.getValue(), "the dragged thumb: 11 * 75 / 90");
        Assertions.assertEquals(SLIDER, click(dialog, 30, 125));
        Assertions.assertEquals(6, slider.getValue(), "a press before the thumb pages back");
    }

    @Test
    void an_open_combo_box_takes_the_next_press_first_and_closes() {
        UiLayer dialog = createDialog(false);
        Recorder listener = new Recorder(dialog);
        ComboBox combo = (ComboBox) requireControl(dialog, COMBO);

        combo.setEntries(List.of("slow", "fast"));
        combo.setSelection(0);

        click(dialog, 105, 65);

        Assertions.assertTrue(combo.isOpen());
        Assertions.assertSame(combo, dialog.findWidgetAt(5, 5), "the open list takes the press over the OK button");
        Assertions.assertNull(click(dialog, 5, 5));
        Assertions.assertFalse(combo.isOpen());
        Assertions.assertEquals(0, combo.getSelection());
        Assertions.assertEquals(List.of(), listener.activated, "the OK button was not pressed");
    }

    @Test
    void a_combo_box_opens_its_list_above_itself_when_the_list_does_not_fit_below() {
        UiLayer dialog = createDialog(false);
        ComboBox combo = (ComboBox) requireControl(dialog, COMBO);

        combo.setEntries(List.of("slow", "normal", "fast"));
        combo.setSelection(2);
        dialog.place(LAYER_SIZE, 100);
        click(dialog, 105, 65);

        Assertions.assertTrue(combo.isOpen());
        Assertions.assertEquals(-3 * ROW_HEIGHT, combo.getListTop(), "80 above the box, 20 below it on the surface");
        Assertions.assertTrue(dialog.handleInput(InputEvent.createPointerMoved(115, 65)));
        Assertions.assertEquals(1, combo.getHoveredEntry(), "the row under the pointer, in surface coordinates");

        click(dialog, 105, 45);

        Assertions.assertFalse(combo.isOpen());
        Assertions.assertEquals(1, combo.getSelection(), "the press on the second row above the box");

        dialog.place(LAYER_SIZE, LAYER_SIZE);
        click(dialog, 105, 65);

        Assertions.assertEquals(ROW_HEIGHT, combo.getListTop(), "the list fits below the box");
        Assertions.assertEquals(ComboBox.NO_SELECTION, combo.getHoveredEntry());
        Assertions.assertTrue(dialog.handleInput(InputEvent.createPointerMoved(115, 95)));
        Assertions.assertEquals(0, combo.getHoveredEntry());

        dialog.handleKey(UiKey.DOWN);

        Assertions.assertEquals(2, combo.getSelection());
        Assertions.assertEquals(ComboBox.NO_SELECTION, combo.getHoveredEntry(), "the key change shows the selection");
    }

    @Test
    void hidden_or_disabled_controls_and_hidden_parents_take_no_presses() {
        UiLayer dialog = createDialog(false);

        requireControl(dialog, OK).setEnabled(false);
        requireControl(dialog, CANCEL).setVisible(false);
        requireControl(dialog, PANEL).setVisible(false);

        Assertions.assertNull(dialog.findWidgetAt(5, 5));
        Assertions.assertNull(dialog.findWidgetAt(65, 5));
        Assertions.assertFalse(requireControl(dialog, LABEL).isShown());
    }

    @Test
    void find_widget_should_return_the_widget_of_an_id_or_a_name() {
        UiLayer dialog = createDialog(false);
        Widget label = requireControl(dialog, LABEL);

        Assertions.assertSame(label, dialog.findWidget(LABEL));
        Assertions.assertSame(label, dialog.findWidget(LABEL_NAME));
        Assertions.assertSame(dialog, label.getLayer());
        Assertions.assertNull(dialog.findWidget(LABEL + PANEL));
        Assertions.assertNull(dialog.findWidget("missing"));
    }

    @Test
    void hiding_the_pressed_control_ends_its_press() {
        UiLayer dialog = createDialog(false);
        Recorder listener = new Recorder(dialog);
        Widget ok = requireControl(dialog, OK);

        dialog.pressAt(5, 5);
        ok.setVisible(false);

        Assertions.assertFalse(dialog.hasPressedWidget());
        Assertions.assertFalse(ok.isPressed());

        ok.setVisible(true);

        Assertions.assertNull(dialog.release(5, 5));
        Assertions.assertEquals(List.of(), listener.activated);
    }

    @Test
    void release_should_reach_the_pressed_widget_also_off_it_and_activate_it_only_on_it() {
        UiLayer layer = new UiLayer("presses", THEME, false);
        Recorder listener = new Recorder(layer);
        PressRecorder recorder = addRecorder(layer);

        layer.pressAt(INSIDE_RECORDER, INSIDE_RECORDER);

        Assertions.assertNull(layer.release(OFF_RECORDER, OFF_RECORDER));
        Assertions.assertFalse(layer.hasPressedWidget());

        layer.pressAt(INSIDE_RECORDER, INSIDE_RECORDER);

        Assertions.assertSame(recorder, layer.release(INSIDE_RECORDER, INSIDE_RECORDER));
        Assertions.assertEquals(List.of("pressed", "released off", "pressed", "released on"), recorder.events,
                                "the widget hears every release after the press ended");
        Assertions.assertEquals(List.of(RECORDER), listener.activated, "only the release on the widget activates it");
    }

    @Test
    void release_should_test_the_point_while_the_widget_still_holds_the_press() {
        UiLayer layer = new UiLayer("presses", THEME, false);
        PressRecorder recorder = addRecorder(layer);
        float reached = RECORDER_SIZE + PRESSED_REACH / 2f;

        Assertions.assertNull(layer.findWidgetAt(reached, INSIDE_RECORDER), "the point lies off the widget while it holds no press");

        layer.pressAt(INSIDE_RECORDER, INSIDE_RECORDER);

        Assertions.assertSame(recorder, layer.release(reached, INSIDE_RECORDER));
        Assertions.assertEquals(List.of("pressed", "released on"), recorder.events);
    }

    @Test
    void the_pressed_widget_hears_a_cancel_whenever_the_layer_drops_its_press() {
        UiLayerStack stack = new UiLayerStack();
        UiLayer layer = new UiLayer("presses", THEME, false);
        Recorder listener = new Recorder(layer);
        PressRecorder recorder = addRecorder(layer);

        layer.pressAt(INSIDE_RECORDER, INSIDE_RECORDER);
        layer.cancelPress();

        layer.pressAt(INSIDE_RECORDER, INSIDE_RECORDER);
        layer.pressAt(INSIDE_RECORDER, INSIDE_RECORDER);
        layer.pressAt(OFF_RECORDER, OFF_RECORDER);

        Assertions.assertEquals(List.of("pressed", "canceled", "pressed", "canceled", "pressed", "canceled"), recorder.events,
                                "a cancel and each new press after a lost release");

        recorder.events.clear();

        layer.pressAt(INSIDE_RECORDER, INSIDE_RECORDER);
        recorder.setVisible(false);
        recorder.setVisible(true);

        stack.push(layer);
        layer.pressAt(INSIDE_RECORDER, INSIDE_RECORDER);
        stack.remove(layer);

        layer.pressAt(INSIDE_RECORDER, INSIDE_RECORDER);
        layer.remove(recorder);

        Assertions.assertEquals(List.of("pressed", "canceled", "pressed", "canceled", "pressed", "canceled"), recorder.events,
                                "hiding the widget, the layer leaving its stack and removing the widget");
        Assertions.assertFalse(recorder.isPressed());
        Assertions.assertEquals(List.of(), listener.activated);
    }

    @Test
    void find_widget_at_should_stop_at_a_solid_widget_over_the_widgets_under_it() {
        UiLayer dialog = createMarkers();
        Widget lower = requireControl(dialog, LOWER_MARKER);
        Widget upper = requireControl(dialog, UPPER_MARKER);
        Cover cover = place(new Cover(), COVER, 0, 0, MARKER_OFFSET, MARKER_OFFSET);
        float covered = MARKER_OFFSET / 2f;

        dialog.add(cover);

        Assertions.assertNull(dialog.findWidgetAt(covered, covered), "the cover keeps the press from the marker under it");
        Assertions.assertSame(cover, dialog.findSolidAt(covered, covered));
        Assertions.assertTrue(dialog.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, covered, covered, false)));
        Assertions.assertFalse(dialog.hasPressedWidget(), "the cover takes the press without an action");
        Assertions.assertSame(upper, dialog.findWidgetAt(OVERLAP, OVERLAP), "beside the cover the topmost marker takes the press");

        upper.setEnabled(false);

        Assertions.assertSame(lower, dialog.findWidgetAt(OVERLAP, OVERLAP), "a disabled widget that is not solid lets the press through");
    }

    @Test
    void combo_box_closes_its_list_when_the_layer_drops_a_press_on_the_list() {
        UiLayer dialog = createDialog(false);
        ComboBox combo = (ComboBox) requireControl(dialog, COMBO);

        combo.setEntries(List.of("slow", "fast"));

        click(dialog, 105, 65);
        dialog.pressAt(105, 85);
        dialog.cancelPress();

        Assertions.assertFalse(combo.isOpen());
        Assertions.assertEquals(1, combo.getSelection(), "the press chose the entry");
    }

    @Test
    void mod_controls_take_presses_through_the_default_rules() {
        UiLayer dialog = createMarkers();
        Recorder listener = new Recorder(dialog);
        MarkerControl upper = (MarkerControl) requireControl(dialog, UPPER_MARKER);

        Assertions.assertEquals(UPPER_MARKER, click(dialog, OVERLAP, OVERLAP));
        Assertions.assertEquals(1, upper.presses);
        Assertions.assertSame(upper, dialog.getFocused());
        Assertions.assertEquals(List.of(UPPER_MARKER), listener.activated);
    }

    @Test
    void dialog_subclasses_replace_the_hit_test_and_the_focus_rule() {
        UiLayer dialog = new FirstMatchLayer();
        Recorder listener = new Recorder(dialog);

        addMarkers(dialog);

        MarkerControl lower = (MarkerControl) requireControl(dialog, LOWER_MARKER);

        Assertions.assertEquals(LOWER_MARKER, click(dialog, OVERLAP, OVERLAP));
        Assertions.assertEquals(1, lower.presses);
        Assertions.assertNull(dialog.getFocused());

        dialog.cancelPress();
        dialog.pressAt(OVERLAP, OVERLAP);
        dialog.cancelPress();

        Assertions.assertNull(dialog.release(OVERLAP, OVERLAP));
        Assertions.assertEquals(List.of(LOWER_MARKER), listener.activated);
    }

    @Test
    void replace_control_should_put_the_replacement_in_the_lookups_the_drawing_order_and_the_live_state() {
        UiLayer dialog = createDialog(false);
        Recorder listener = new Recorder(dialog);
        TextWidget cancel = Assertions.assertInstanceOf(TextWidget.class, requireControl(dialog, CANCEL));
        MarkerControl marker = new MarkerControl();

        cancel.setText("Back");
        dialog.setHovered(cancel);
        dialog.setFocused(requireControl(dialog, INPUT));

        Assertions.assertSame(marker, dialog.replaceWidget(cancel, marker));
        Assertions.assertSame(marker, dialog.findWidget(CANCEL));
        Assertions.assertSame(marker, dialog.getChildren().get(1));
        Assertions.assertFalse(dialog.getAllWidgets().contains(cancel));
        Assertions.assertSame(dialog, marker.getLayer());
        Assertions.assertNull(cancel.getLayer());
        Assertions.assertSame(cancel, marker.replaced);
        Assertions.assertEquals("Back", marker.getText());
        Assertions.assertSame(marker, dialog.getHovered());
        Assertions.assertTrue(marker.isHovered());
        Assertions.assertFalse(cancel.isHovered());

        Assertions.assertEquals(CANCEL, click(dialog, 65, 5));
        Assertions.assertEquals(1, marker.presses);
        Assertions.assertEquals(List.of(CANCEL), listener.activated);
    }

    @Test
    void replace_control_should_keep_the_parent_the_hidden_state_and_refuse_foreign_controls() {
        UiLayer dialog = createDialog(false);
        Container panel = (Container) requireControl(dialog, PANEL);
        Widget label = requireControl(dialog, LABEL);
        MarkerControl marker = new MarkerControl();

        label.setVisible(false);
        dialog.replaceWidget(label, marker);

        Assertions.assertSame(panel, marker.getParent());
        Assertions.assertEquals(List.of(marker), panel.getChildren());
        Assertions.assertNull(label.getParent());
        Assertions.assertFalse(marker.isVisible());
        Assertions.assertThrows(IllegalArgumentException.class, () -> dialog.replaceWidget(label, new MarkerControl()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> dialog.replaceWidget(requireControl(dialog, OK), marker));
    }

    @Test
    void draw_should_report_a_failed_resource_as_a_control_draw_exception() {
        try (ImageCanvas canvas = new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE)) {
            UiLayer dialog = createMarkers();
            MarkerControl upper = (MarkerControl) requireControl(dialog, UPPER_MARKER);

            canvas.begin(CANVAS_SIZE, CANVAS_SIZE);
            dialog.draw(canvas);

            upper.imageMissing = true;

            WidgetDrawException exception = Assertions.assertThrows(WidgetDrawException.class, () -> dialog.draw(canvas));

            canvas.end();

            Assertions.assertInstanceOf(IOException.class, exception.getCause());
            Assertions.assertEquals("Marker 22 has no image.", exception.getMessage());
        }
    }
}
