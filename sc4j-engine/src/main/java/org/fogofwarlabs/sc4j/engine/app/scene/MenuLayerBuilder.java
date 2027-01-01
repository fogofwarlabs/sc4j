package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Builds {@link UiLayer} instances of the code-built dialogs of the engine's default scenes: a centered layer with a title and a column of rows
 * below it in the order they are added. A row is a labelled list ({@link ComboBox}), a labelled text input ({@link TextInput}), a labelled value
 * ({@link Label}), a line of text, a table ({@link TableBox}), any widget a number of rows high, or a button. Each method that adds a row returns
 * its control, which the owner fills and binds in the layer's controller ({@link UiLayer#getController}).
 * <p>
 * Lists take the ids from {@link MenuLayerUtils#FIRST_LIST_ID} and buttons the ids from {@link MenuLayerUtils#FIRST_BUTTON_ID}, in the order
 * they are added. The first button is the default control and the last of two or more the cancel control; the first text input takes the
 * focus.
 */
public final class MenuLayerBuilder {
    /**
     * The width of a dialog without a set width.
     */
    public static final int DEFAULT_WIDTH = 420;
    /**
     * The room between a dialog's edges and its rows.
     */
    public static final @NotNull StyleKey<Float> MARGIN = StyleKey.of("menu-margin", 16f);
    /**
     * The height of a row and the gap below it.
     */
    public static final @NotNull StyleKey<Float> ROW_HEIGHT = StyleKey.of("menu-row-height", 32f);
    /**
     * The gap between two rows.
     */
    public static final @NotNull StyleKey<Float> ROW_GAP = StyleKey.of("menu-row-gap", 8f);
    /**
     * The width of a row's label.
     */
    public static final @NotNull StyleKey<Float> LABEL_WIDTH = StyleKey.of("menu-label-width", 160f);

    private static final int TITLE_ID = 1;

    private final int width;
    private final float margin;
    private final float rowHeight;
    private final float rowGap;
    private final float labelWidth;

    private final @NotNull UiLayer layer;
    private final @NotNull Panel panel;

    private float top;
    private int listCount;
    private @Nullable Button lastButton;
    private int buttonCount;

    /**
     * Creates a {@link MenuLayerBuilder} instance of a dialog {@value #DEFAULT_WIDTH} wide.
     *
     * @param name  the layer's name
     * @param theme the theme of the widgets
     * @param modal {@code true} for a popup that takes every input, {@code false} for the dialog of a scene
     * @param title the title
     */
    public MenuLayerBuilder(@NotNull String name, @NotNull Theme theme, boolean modal, @NotNull String title) {
        this(name, theme, modal, title, DEFAULT_WIDTH);
    }

    /**
     * Creates a {@link MenuLayerBuilder} instance.
     *
     * @param name  the layer's name
     * @param theme the theme of the widgets
     * @param modal {@code true} for a popup that takes every input, {@code false} for the dialog of a scene
     * @param title the title
     * @param width the dialog's width
     */
    public MenuLayerBuilder(@NotNull String name, @NotNull Theme theme, boolean modal, @NotNull String title, int width) {
        Label shownTitle = new Label(title);

        this.width      = width;
        this.margin     = theme.getSize(MARGIN);
        this.rowHeight  = theme.getSize(ROW_HEIGHT);
        this.rowGap     = theme.getSize(ROW_GAP);
        this.labelWidth = theme.getSize(LABEL_WIDTH);

        this.layer = new UiLayer(name, theme, modal);
        this.panel = new Panel();

        this.top         = this.margin;
        this.listCount   = 0;
        this.lastButton  = null;
        this.buttonCount = 0;

        this.layer.setPlacement(UiLayer.Placement.CENTERED);
        this.layer.add(this.panel);

        shownTitle.setId(TITLE_ID);
        shownTitle.setTextAlignment(TextAlignment.CENTER);
        this.addRow(shownTitle, this.getFieldHeight());
    }

    private float getFieldHeight() {
        return this.rowHeight - this.rowGap;
    }

    /**
     * Adds a row of a labelled list; the owner fills it ({@link MenuLayerUtils#fill}).
     *
     * @param label the label
     * @return the row's list, with the next list id
     */
    public @NotNull ComboBox addList(@NotNull String label) {
        ComboBox list = new ComboBox();

        list.setId(MenuLayerUtils.FIRST_LIST_ID + this.listCount);
        this.listCount++;

        return this.addLabelledRow(label, list);
    }

    /**
     * Adds a row of a labelled text input, which starts empty; the first input of the dialog takes the focus.
     *
     * @param label         the label
     * @param maximumLength the most code points the text takes
     * @return the row's input
     */
    public @NotNull TextInput addInput(@NotNull String label, int maximumLength) {
        TextInput input = new TextInput(maximumLength);

        this.addLabelledRow(label, input);

        if (this.layer.findFocused() == null) {
            this.layer.setFocused(input);
        }

        return input;
    }

    /**
     * Adds a row of a labelled value the user cannot edit.
     *
     * @param label the label
     * @param value the value shown
     * @return the row's value, whose text the owner may change
     */
    public @NotNull Label addValue(@NotNull String label, @NotNull String value) {
        return this.addLabelledRow(label, new Label(value));
    }

    /**
     * Adds a row of one centered line of text across the dialog's width.
     *
     * @param text the text
     * @return the row's line, whose text the owner may change
     */
    public @NotNull Label addText(@NotNull String text) {
        Label line = new Label(text);

        line.setTextAlignment(TextAlignment.CENTER);

        return this.addRow(line, this.getFieldHeight());
    }

    /**
     * Adds a table across the dialog's width, high enough for its header and the given number of rows.
     *
     * @param rowCount     the number of rows the table shows, at least {@code 1}
     * @param columnShares the share of each column of the width, in order, as in {@link TableBox}
     * @param headers      the header texts of the columns, or an empty list for a table without a header row
     * @param latencyShown whether the rows' latency bars show at the right
     * @return the added table, without rows
     */
    public @NotNull TableBox addTable(int rowCount, float @NotNull [] columnShares, @NotNull List<@NotNull String> headers, boolean latencyShown) {
        int lineCount = headers.isEmpty() ? rowCount : rowCount + 1;
        int lineHeight = Math.max(Math.round(this.getFieldHeight()), 1);

        return this.addRow(new TableBox(lineHeight, columnShares, headers, latencyShown), lineCount * lineHeight);
    }

    /**
     * Adds a widget across the dialog's width, as high as the given number of rows.
     *
     * @param <W>      the class of the widget
     * @param widget   the widget, in no container
     * @param rowCount the number of rows the widget takes, at least {@code 1}
     * @return the widget
     */
    public <W extends Widget> @NotNull W addWidget(@NotNull W widget, int rowCount) {
        return this.addRow(widget, rowCount * this.rowHeight - this.rowGap);
    }

    /**
     * Adds a button across the dialog's width. The first button is the default control; the last of two or more is the cancel control.
     *
     * @param label the label
     * @return the added button, with the next button id
     */
    public @NotNull Button addButton(@NotNull String label) {
        Button button = new Button(label);
        Button previous = this.lastButton;

        button.setId(MenuLayerUtils.FIRST_BUTTON_ID + this.buttonCount);
        button.setTextAlignment(TextAlignment.CENTER);
        button.setDefault(previous == null);
        button.setCancel(previous != null);

        if (previous != null) {
            previous.setCancel(false);
        }

        this.lastButton = button;
        this.buttonCount++;

        return this.addRow(button, this.getFieldHeight());
    }

    /**
     * Builds the dialog: sizes the layer to its rows. A later call sizes it again and returns the same layer.
     *
     * @return the dialog's layer, centered
     */
    public @NotNull UiLayer build() {
        float height = this.top + this.margin;

        this.panel.setBounds(0, 0, this.width, height);
        this.layer.setBounds(0, 0, this.width, height);

        return this.layer;
    }

    private <W extends Widget> @NotNull W addLabelledRow(@NotNull String label, @NotNull W control) {
        Label caption = new Label(label);

        float fieldHeight = this.getFieldHeight();

        caption.setBounds(this.margin, this.top, this.labelWidth, fieldHeight);
        control.setBounds(this.margin + this.labelWidth, this.top, this.width - 2 * this.margin - this.labelWidth, fieldHeight);
        this.panel.add(caption);
        this.panel.add(control);

        this.top += this.rowHeight;

        return control;
    }

    private <W extends Widget> @NotNull W addRow(@NotNull W widget, float height) {
        widget.setBounds(this.margin, this.top, this.width - 2 * this.margin, height);
        this.panel.add(widget);

        this.top += height + this.rowGap;

        return widget;
    }
}
