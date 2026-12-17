package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Builds the code-built dialogs of the engine's default scenes: a centered layer with a title, a column of labelled lists ({@link ComboBox},
 * ids from {@value #FIRST_LIST_ID}) and a column of buttons (ids from {@value #FIRST_BUTTON_ID}); the owner fills the lists and binds the
 * buttons in the layer's controller.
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

    private static final int TITLE_ID = 1;

    private static final int WIDTH = 420;
    private static final int MARGIN = 16;
    private static final int ROW_HEIGHT = 32;
    private static final int LABEL_WIDTH = 160;
    private static final int ROW_GAP = 8;

    /**
     * Creates a {@link UiLayer} instance of a dialog.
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
        int innerWidth = WIDTH - 2 * MARGIN;
        int height = MARGIN + ROW_HEIGHT * (1 + lists.size() + buttons.size()) + MARGIN;
        UiLayer layer = new UiLayer(name, theme, modal);
        Panel panel = new Panel();
        Label shownTitle = new Label(title);
        int top = MARGIN;

        shownTitle.setTextAlignment(TextAlignment.CENTER);
        panel.setBounds(0, 0, WIDTH, height);
        panel.add(place(shownTitle, TITLE_ID, MARGIN, top, innerWidth));

        for (int index = 0; index < lists.size(); index++) {
            top += ROW_HEIGHT;

            panel.add(place(new Label(lists.get(index)), 0, MARGIN, top, LABEL_WIDTH));
            panel.add(place(new ComboBox(), FIRST_LIST_ID + index, MARGIN + LABEL_WIDTH, top, innerWidth - LABEL_WIDTH));
        }

        for (int index = 0; index < buttons.size(); index++) {
            Button button = new Button(buttons.get(index));

            top += ROW_HEIGHT;

            button.setTextAlignment(TextAlignment.CENTER);
            button.setDefault(index == 0);
            button.setCancel(index == buttons.size() - 1 && buttons.size() > 1);
            panel.add(place(button, FIRST_BUTTON_ID + index, MARGIN, top, innerWidth));
        }

        layer.setBounds(0, 0, WIDTH, height);
        layer.setPlacement(UiLayer.Placement.CENTERED);
        layer.add(panel);

        return layer;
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

    private static @NotNull Widget place(@NotNull Widget widget, int id, int x, int y, int width) {
        widget.setId(id);
        widget.setBounds(x, y, width, ROW_HEIGHT - ROW_GAP);

        return widget;
    }

    private MenuLayerUtils() {
    }
}
