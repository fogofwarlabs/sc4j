package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.ui.model.ListModel;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the items of a widget that lists them in rows of a fixed height to select one from, as a {@link ListModel}: a press selects the row under
 * it, Up and Down move the selection by one, Page Up and Page Down by the shown rows less one, Home and End to the ends, and the wheel scrolls. A
 * moved selection is scrolled into view.
 * <p>
 * The widget reports a change of the selected row by the pointer or a key ({@link #reportChanged}), and is activated only by a double press
 * ({@link UiLayer#isDoublePress}) on the row that is already selected, at its release. A press beside the rows changes and activates nothing, and
 * Enter is left to the layer's default widget.
 *
 * @param <T> the type of the items
 */
public abstract class ListWidget<T> extends Widget {
    /**
     * The selection of a widget without a selected item.
     */
    public static final int NO_SELECTION = ListModel.NO_SELECTION;

    private final @NotNull ListModel<T> model;

    /**
     * The selected row that the held press hit as a double press, or {@link #NO_SELECTION}.
     */
    private int doublePressedRow;

    /**
     * Creates a {@link ListWidget} instance without items.
     */
    protected ListWidget() {
        this.model = new ListModel<>();

        this.doublePressedRow = NO_SELECTION;
    }

    /**
     * @return the items, the selected item and the first shown row
     */
    protected final @NotNull ListModel<T> getModel() {
        return this.model;
    }

    /**
     * @return the height of one row
     */
    public abstract float getRowHeight();

    /**
     * Returns the top edge of the first shown row relative to the widget. The default returns {@code 0}.
     *
     * @return the height of what the widget shows above its rows
     */
    protected float getRowsTop() {
        return 0;
    }

    /**
     * @return the index of the selected item, or {@link #NO_SELECTION}
     */
    public final int getSelection() {
        return this.model.getSelection();
    }

    /**
     * Sets the selected item and scrolls it into view.
     *
     * @param selection the item index, or {@link #NO_SELECTION}; an index that is not an item's clears the selection
     */
    public final void setSelection(int selection) {
        this.model.select(selection, this.getVisibleRowCount());
    }

    /**
     * @return the index of the item in the top row
     */
    public final int getFirstVisibleRow() {
        return this.model.getFirstRow();
    }

    /**
     * @return the number of whole rows the widget shows, at least {@code 1}
     */
    public final int getVisibleRowCount() {
        return Math.max(1, (int) ((this.getHeight() - this.getRowsTop()) / this.getRowHeight()));
    }

    /**
     * @return {@code true} always: a list takes presses
     */
    @Override
    public boolean isPressable() {
        return true;
    }

    /**
     * @return {@code true} always: a list takes the focus
     */
    @Override
    public boolean isFocusable() {
        return true;
    }


    /**
     * Called when a left press goes to the widget: selects the row under the pointer.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code false} always: a double press activates at its release
     */
    @Override
    protected boolean onPressed(float x, float y) {
        UiLayer layer = this.findLayer();
        int selection = this.model.getSelection();
        boolean onRow = this.model.selectAt(y - this.getRowsTop(), this.getRowHeight(), this.getVisibleRowCount());
        boolean activating = onRow && this.model.getSelection() == selection && layer != null && layer.isDoublePress();

        this.doublePressedRow = activating ? selection : NO_SELECTION;

        this.reportChange(selection);

        return false;
    }

    /**
     * Called when the press of the widget is released, on the widget or elsewhere: the press selected already.
     *
     * @param x      the x relative to the widget
     * @param y      the y relative to the widget
     * @param inside {@code true} if the release lies on the widget (a press there would go to it), {@code false} if it lies elsewhere
     * @return {@code true} if the press was a double press on the row that was already selected and still is, {@code false} otherwise
     */
    @Override
    protected boolean onReleased(float x, float y, boolean inside) {
        return this.doublePressedRow != NO_SELECTION && this.doublePressedRow == this.model.getSelection();
    }

    /**
     * Activates the widget: a list reports no activation by Enter or a hotkey.
     *
     * @return {@code false} always
     */
    @Override
    public boolean activate() {
        return false;
    }

    /**
     * Takes a key while the widget has the focus: Up and Down move the selection by one, from the first item without a selection; Page Up,
     * Page Down, Home and End move it as {@link ListModel#moveSelection} does.
     *
     * @param key the key
     * @return {@code true} if the widget used the key, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleKey(@NotNull UiKey key) {
        int selection = this.model.getSelection();

        switch (key) {
            case UP, DOWN -> this.model.step(key == UiKey.DOWN, this.getVisibleRowCount());
            case HOME, END, PAGE_UP, PAGE_DOWN -> this.model.moveSelection(key, this.getVisibleRowCount());
            default -> {
                return false;
            }
        }

        this.reportChange(selection);

        return true;
    }

    private void reportChange(int previousSelection) {
        if (this.model.getSelection() != previousSelection) {
            this.reportChanged();
        }
    }

    /**
     * Takes wheel steps while the widget is hovered or focused: scrolls the rows.
     *
     * @param steps the steps, positive toward the end
     * @return {@code true} always
     */
    @Override
    public boolean handleWheel(int steps) {
        this.model.scrollTo(this.model.getFirstRow() + steps, this.getVisibleRowCount());

        return true;
    }
}
