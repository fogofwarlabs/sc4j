package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that lists and tables report a changed selection as a change and only a double press on the selected row as an activation.
 */
final class ListWidgetTest {
    private static final int ROW_HEIGHT = 10;
    private static final int ROW_COUNT = 2;
    private static final int WIDTH = 60;
    private static final int HEIGHT = 50;
    private static final int TEXT_COLOR = 0xFFFFFFFF;

    /**
     * The middles of the first two rows of a list without a header, of a table's header and of the empty space below the rows.
     */
    private static final int FIRST_ROW = 5;
    private static final int SECOND_ROW = 15;
    private static final int HEADER = 5;
    private static final int EMPTY_SPACE = 45;

    private static @NotNull ListBox createList() {
        ListBox list = new ListBox();

        list.setEntries(List.of("a", "b"));

        return list;
    }

    private static @NotNull TableBox createTable() {
        TableBox table = new TableBox(ROW_HEIGHT, new float[]{1}, List.of("Name"), false);

        table.setRows(List.of(new TableRow(List.of("a"), TEXT_COLOR, null), new TableRow(List.of("b"), TEXT_COLOR, null)));

        return table;
    }

    /**
     * Creates a layer of the list alone that notes its changes and activations with the selected row.
     */
    private static @NotNull UiLayer host(@NotNull ListWidget<?> list, @NotNull List<@NotNull String> events) {
        UiLayer layer = new UiLayer("list", new Theme.Builder().set(Widget.ROW_HEIGHT, (float) ROW_HEIGHT).build(), false);

        list.setBounds(0, 0, WIDTH, HEIGHT);
        layer.setBounds(0, 0, WIDTH, HEIGHT);
        layer.add(list);
        layer.getController().bind(list)
             .onChanged(changed -> events.add("changed " + changed.getSelection()))
             .onActivated(activated -> events.add("activated " + activated.getSelection()));

        return layer;
    }

    private static void click(@NotNull UiLayer layer, float y, boolean doublePress) {
        layer.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, 1, y, doublePress));
        layer.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, 1, y));
    }

    /**
     * Presses the rows of a list whose first row begins at an offset, and checks what it reports.
     */
    private static void checkPresses(@NotNull ListWidget<?> list, int rowsTop) {
        List<String> events = new ArrayList<>();
        UiLayer layer = host(list, events);

        click(layer, rowsTop + SECOND_ROW, false);
        Assertions.assertEquals(List.of("changed 1"), events, "a press selects the row under it");

        click(layer, rowsTop + SECOND_ROW, false);
        Assertions.assertEquals(List.of("changed 1"), events, "a press on the selected row chooses nothing new");

        click(layer, rowsTop + SECOND_ROW, true);
        Assertions.assertEquals(List.of("changed 1", "activated 1"), events, "a double press on the selected row activates");

        click(layer, rowsTop + FIRST_ROW, true);
        Assertions.assertEquals(List.of("changed 1", "activated 1", "changed 0"), events, "a double press that lands on another row selects it");

        click(layer, EMPTY_SPACE, false);
        click(layer, EMPTY_SPACE, true);
        Assertions.assertEquals(List.of("changed 1", "activated 1", "changed 0"), events, "the empty space activates nothing");
        Assertions.assertEquals(0, list.getSelection());
    }

    @Test
    void a_press_reports_a_changed_selection_and_a_double_press_on_the_selected_row_an_activation() {
        checkPresses(createList(), 0);
        checkPresses(createTable(), ROW_HEIGHT);
    }

    @Test
    void the_header_of_a_table_changes_and_activates_nothing() {
        TableBox table = createTable();
        List<String> events = new ArrayList<>();
        UiLayer layer = host(table, events);

        table.setSelection(1);
        click(layer, HEADER, false);
        click(layer, HEADER, true);

        Assertions.assertEquals(List.of(), events);
        Assertions.assertEquals(1, table.getSelection());
    }

    @Test
    void a_double_press_released_beside_the_list_activates_nothing() {
        ListBox list = createList();
        List<String> events = new ArrayList<>();
        UiLayer layer = host(list, events);

        list.setSelection(0);
        layer.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, 1, FIRST_ROW, true));
        layer.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, WIDTH + 1, FIRST_ROW));

        Assertions.assertEquals(List.of(), events);
    }

    @Test
    void a_double_press_whose_row_loses_the_selection_before_the_release_activates_nothing() {
        ListBox list = createList();
        List<String> events = new ArrayList<>();
        UiLayer layer = host(list, events);

        list.setSelection(0);
        layer.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, 1, FIRST_ROW, true));
        layer.handleKey(UiKey.DOWN);
        layer.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, 1, FIRST_ROW));
        Assertions.assertEquals(List.of("changed 1"), events, "a key selected another row");

        layer.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, 1, SECOND_ROW, true));
        list.setEntries(List.of("c"));
        layer.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, 1, SECOND_ROW));
        Assertions.assertEquals(List.of("changed 1"), events, "new entries cleared the selection");
    }

    @Test
    void keys_report_a_changed_selection_and_enter_is_left_to_the_default_widget() {
        for (ListWidget<?> list : List.of(createList(), createTable())) {
            List<String> events = new ArrayList<>();
            UiLayer layer = host(list, events);
            Button open = new Button("");

            open.setDefault(true);
            layer.add(open);
            layer.getController().bind(open).onActivated(button -> events.add("open"));
            layer.setFocused(list);

            layer.handleKey(UiKey.DOWN);
            layer.handleKey(UiKey.END);
            layer.handleKey(UiKey.DOWN);
            layer.handleKey(UiKey.ENTER);

            Assertions.assertEquals(List.of("changed 0", "changed 1", "open"), events, "a key that does not move the selection reports nothing");
            Assertions.assertEquals(ROW_COUNT - 1, list.getSelection());
        }
    }
}
