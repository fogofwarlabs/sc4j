package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.client.ui.ComboBox;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Creates the code-built dialogs of the engine's default scenes that hold a title, labelled lists ({@link ComboBox}, ids from
 * {@value #FIRST_LIST_ID}) and buttons (ids from {@value #FIRST_BUTTON_ID}) through a {@link MenuLayerBuilder}, and fills and reads their lists
 * by index; the owner binds the buttons in the layer's controller.
 */
public final class MenuLayerUtils {
    /**
     * The id of the first list; the next lists count up.
     */
    public static final int FIRST_LIST_ID = 100;
    /**
     * The id of the first button; the next buttons count up.
     */
    public static final int FIRST_BUTTON_ID = 10;

    /**
     * Creates a {@link UiLayer} instance of a dialog of lists and buttons.
     *
     * @param name    the layer's name
     * @param theme   the theme of the widgets
     * @param modal   {@code true} for a popup that takes every input, {@code false} for the dialog of a scene
     * @param title   the title
     * @param lists   the labels of the lists, in order
     * @param buttons the labels of the buttons, in order; the first is the default control, the last the cancel control
     * @return the created {@link UiLayer} instance, centered
     */
    public static @NotNull UiLayer create(@NotNull String name, @NotNull Theme theme, boolean modal, @NotNull String title,
                                          @NotNull List<@NotNull String> lists, @NotNull List<@NotNull String> buttons) {
        MenuLayerBuilder builder = new MenuLayerBuilder(name, theme, modal, title);

        for (String list : lists) {
            builder.addList(list);
        }

        for (String button : buttons) {
            builder.addButton(button);
        }

        return builder.build();
    }

    /**
     * Fills a list of a dialog and selects an entry.
     *
     * @param layer     the dialog
     * @param index     the list's index among the dialog's lists
     * @param entries   the shown entries
     * @param selection the index of the selected entry; a negative value selects the first
     */
    public static void fill(@NotNull UiLayer layer, int index, @NotNull List<@NotNull String> entries, int selection) {
        ComboBox box = layer.getController().get(FIRST_LIST_ID + index, ComboBox.class);

        box.setEntries(entries);
        box.setSelection(Math.max(selection, 0));
    }

    /**
     * Reads the selected entry of a list of a dialog.
     *
     * @param layer the dialog
     * @param index the list's index among the dialog's lists
     * @return the selected entry's index, {@code 0} without selection
     */
    public static int readSelection(@NotNull UiLayer layer, int index) {
        return Math.max(layer.getController().get(FIRST_LIST_ID + index, ComboBox.class).getSelection(), 0);
    }

    private MenuLayerUtils() {
    }
}
