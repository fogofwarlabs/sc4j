package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that the code-built dialogs of the default scenes stack their rows and number, focus and mark their controls.
 */
final class MenuLayerBuilderTest {
    private static final float @NotNull [] HALVES = {0.5f, 0.5f};

    @Test
    void build_should_stack_the_rows_in_order_inside_the_dialog() {
        MenuLayerBuilder builder = new MenuLayerBuilder("dialog", Theme.EMPTY, false, "Title");
        List<Widget> rows = List.of(builder.addList("Map"), builder.addInput("Name", 16), builder.addValue("Host", "-"), builder.addText("Ready"),
                                    builder.addTable(3, HALVES, List.of("Name", "Map"), false), builder.addWidget(new ChatLogBox(10), 2),
                                    builder.addButton("OK"));
        UiLayer layer = builder.build();
        float bottom = 0;

        for (Widget row : rows) {
            Assertions.assertTrue(row.getTop() >= bottom, "The row " + row + " overlaps the row above it.");
            Assertions.assertTrue(row.getLeft() >= 0 && row.getLeft() + row.getWidth() <= layer.getWidth(), "The row " + row + " leaves the dialog.");

            bottom = row.getTop() + row.getHeight();
        }

        Assertions.assertTrue(bottom <= layer.getHeight());
        Assertions.assertEquals(UiLayer.Placement.CENTERED, layer.getPlacement());
    }

    @Test
    void add_table_should_show_the_requested_rows_below_its_header() {
        MenuLayerBuilder builder = new MenuLayerBuilder("tables", Theme.EMPTY, false, "Tables");
        TableBox headed = builder.addTable(3, HALVES, List.of("Name", "Map"), true);
        TableBox plain = builder.addTable(4, HALVES, List.of(), false);

        builder.build();

        Assertions.assertEquals(3, headed.getVisibleRowCount());
        Assertions.assertEquals(4, plain.getVisibleRowCount());
    }

    @Test
    void add_button_should_make_the_first_button_default_and_the_last_cancel() {
        MenuLayerBuilder builder = new MenuLayerBuilder("buttons", Theme.EMPTY, true, "Buttons");
        Button first = builder.addButton("First");
        Button second = builder.addButton("Second");
        Button last = builder.addButton("Last");
        MenuLayerBuilder single = new MenuLayerBuilder("button", Theme.EMPTY, true, "Button");
        Button only = single.addButton("Only");

        Assertions.assertTrue(first.isDefault() && !first.isCancel());
        Assertions.assertTrue(!second.isDefault() && !second.isCancel());
        Assertions.assertTrue(!last.isDefault() && last.isCancel());
        Assertions.assertTrue(only.isDefault() && !only.isCancel());
        Assertions.assertEquals(MenuLayerUtils.FIRST_BUTTON_ID + 2, last.getId());
    }

    @Test
    void add_list_should_number_the_lists_for_fill_and_read_selection() {
        MenuLayerBuilder builder = new MenuLayerBuilder("lists", Theme.EMPTY, false, "Lists");
        ComboBox first = builder.addList("First");

        builder.addText("Between");

        ComboBox second = builder.addList("Second");
        UiLayer layer = builder.build();

        MenuLayerUtils.fill(layer, 1, List.of("a", "b", "c"), 2);

        Assertions.assertEquals(List.of(), first.getEntries());
        Assertions.assertEquals(List.of("a", "b", "c"), second.getEntries());
        Assertions.assertEquals(2, MenuLayerUtils.readSelection(layer, 1));
    }

    @Test
    void add_input_should_focus_the_first_input() {
        MenuLayerBuilder builder = new MenuLayerBuilder("inputs", Theme.EMPTY, true, "Inputs");
        TextInput first = builder.addInput("First", 8);

        builder.addInput("Second", 8);

        Assertions.assertSame(first, builder.build().findFocused());
    }
}
