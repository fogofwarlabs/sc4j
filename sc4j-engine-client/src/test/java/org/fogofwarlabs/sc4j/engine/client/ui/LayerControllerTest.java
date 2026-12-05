package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the behaviour a layer's controller attaches to widgets built in code: handlers by widget, id and name in binding order, value changes
 * of the value widgets, hovers and cancels, typed access, and bindings across replacement and removal.
 */
final class LayerControllerTest {
    private static final float ROW_HEIGHT = 10;

    private static final int OK = 1;
    private static final int CHECK = 2;
    private static final int LIST = 3;
    private static final int COMBO = 4;
    private static final int SLIDER = 5;
    private static final int INPUT = 6;
    private static final @NotNull String OK_NAME = "ok";

    private static <W extends Widget> @NotNull W place(@NotNull UiLayer layer, @NotNull W widget, int id, int y) {
        widget.setId(id);
        widget.setBounds(0, y, 50, ROW_HEIGHT * 2);
        layer.add(widget);

        return widget;
    }

    /**
     * Creates a {@link UiLayer} instance of 100 by 200 at the origin: an OK button named {@value #OK_NAME}, a check box, a list, a combo box, a
     * slider and a text input, one under the other every 30 pixels.
     *
     * @return the created {@link UiLayer} instance
     */
    private static @NotNull UiLayer createLayer() {
        UiLayer layer = new UiLayer("test", Theme.builder().set(Widget.ROW_HEIGHT, ROW_HEIGHT).build(), false);

        layer.setBounds(0, 0, 100, 200);

        place(layer, new Button("OK"), OK, 0).setName(OK_NAME);
        place(layer, new CheckBox("Check", false), CHECK, 30);
        place(layer, new ListBox(), LIST, 60).setEntries(List.of("a", "b", "c"));
        place(layer, new ComboBox(), COMBO, 90).setEntries(List.of("slow", "fast"));
        place(layer, new ScrollBar(), SLIDER, 120).setRange(0, 10);
        place(layer, new TextInput(8), INPUT, 150);

        return layer;
    }

    private static void click(@NotNull UiLayer layer, float x, float y) {
        layer.pressAt(x, y);
        layer.release(x, y);
    }

    @Test
    void bindings_run_by_widget_id_and_name_in_binding_order() {
        UiLayer layer = createLayer();
        LayerController controller = layer.getController();
        Button ok = controller.get(OK, Button.class);
        List<String> calls = new ArrayList<>();

        controller.bindAll().onActivated(widget -> calls.add("all " + widget.getId()));
        controller.bind(ok).onActivated(button -> calls.add("widget " + button.getText()));
        controller.bind(OK, Button.class).onActivated(button -> calls.add("id")).onActivated(button -> calls.add("id again"));
        controller.bind(OK_NAME).onActivated(widget -> calls.add("name"));
        controller.bind(CHECK).onActivated(widget -> calls.add("check"));

        click(layer, 5, 5);

        Assertions.assertEquals(List.of("all 1", "widget OK", "id", "id again", "name"), calls);
    }

    @Test
    void value_widgets_report_the_changes_of_the_user() {
        UiLayer layer = createLayer();
        LayerController controller = layer.getController();
        List<Integer> changed = new ArrayList<>();
        List<Integer> activated = new ArrayList<>();

        controller.bindAll().onChanged(widget -> changed.add(widget.getId())).onActivated(widget -> activated.add(widget.getId()));

        click(layer, 5, 5);
        click(layer, 5, 35);

        layer.setFocused(controller.get(LIST, ListBox.class));
        layer.handleKey(UiKey.DOWN);
        layer.handleKey(UiKey.HOME);
        layer.handleKey(UiKey.END);

        layer.setFocused(controller.get(COMBO, ComboBox.class));
        layer.handleKey(UiKey.DOWN);

        layer.setFocused(controller.get(SLIDER, ScrollBar.class));
        layer.handleKey(UiKey.END);
        layer.setHovered(controller.get(SLIDER, ScrollBar.class));
        layer.handleWheel(1);

        layer.setFocused(controller.get(INPUT, TextInput.class));
        layer.handleCharacter('x');
        layer.handleKey(UiKey.LEFT);

        Assertions.assertEquals(List.of(CHECK, LIST, LIST, COMBO, SLIDER, INPUT), changed, "the list and the slider report moves that change only");
        Assertions.assertEquals(List.of(OK, CHECK), activated);
    }

    @Test
    void hovers_and_cancels_reach_their_handlers() {
        UiLayer layer = createLayer();
        LayerController controller = layer.getController();
        List<Integer> hovered = new ArrayList<>();
        int[] cancels = {0};

        controller.bind(OK).onHovered(widget -> hovered.add(widget.getId()));
        controller.onCancelled(() -> cancels[0]++);

        layer.setHovered(controller.get(CHECK, CheckBox.class));
        layer.setHovered(controller.get(OK, Button.class));
        layer.handleKey(UiKey.ESCAPE);

        Assertions.assertEquals(List.of(OK), hovered);
        Assertions.assertEquals(1, cancels[0]);
    }

    @Test
    void get_should_return_typed_widgets_and_fail_for_missing_widgets_and_other_classes() {
        UiLayer layer = createLayer();
        LayerController controller = layer.getController();

        Assertions.assertSame(layer.findWidget(OK), controller.get(OK_NAME, Button.class));
        Assertions.assertSame(layer.findWidget(COMBO), controller.get(COMBO, Widget.class));
        Assertions.assertThrows(IllegalStateException.class, () -> controller.get(OK, ComboBox.class));
        Assertions.assertThrows(IllegalStateException.class, () -> controller.get(OK + INPUT, Button.class));
        Assertions.assertThrows(IllegalStateException.class, () -> controller.get("missing", Button.class));
        Assertions.assertThrows(IllegalArgumentException.class, () -> controller.bind(Widget.NO_ID));

        controller.bind(OK, ComboBox.class).onActivated(box -> box.setSelection(0));

        Assertions.assertThrows(IllegalStateException.class, () -> click(layer, 5, 5), "an event of a widget of another class fails");
    }

    @Test
    void id_bindings_hold_for_a_replacement_and_widget_bindings_end_when_the_widget_leaves() {
        UiLayer layer = createLayer();
        LayerController controller = layer.getController();
        Button ok = controller.get(OK, Button.class);
        Button replacement = new Button("Start");
        List<String> calls = new ArrayList<>();

        controller.bind(OK, Button.class).onActivated(widget -> calls.add("id " + widget.getText()));
        controller.bind(ok).onActivated(widget -> calls.add("old widget"));
        layer.replaceWidget(ok, replacement);
        controller.bind(replacement).onActivated(widget -> calls.add("new widget"));

        click(layer, 5, 5);
        layer.remove(replacement);
        layer.add(replacement);
        click(layer, 5, 5);

        Assertions.assertEquals(List.of("id OK", "new widget", "id OK"), calls, "the replacement keeps the id and the text; widget bindings end");
        Assertions.assertEquals(OK_NAME, replacement.getName());
    }
}
