package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.model.ListModel;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Lists entries in rows of a fixed height to select one from, on a {@link ListModel}: a press selects the row under it, Up and Down move the
 * selection by one, Page Up and Page Down by the shown rows less one, Home and End to the ends, and the wheel scrolls. The selection stays
 * visible when it moves, and a selection the user moves is reported ({@link #reportChanged}). Its look is the theme's {@link #SKIN}.
 */
public class ListBox extends Widget {
    /**
     * The selection of a list without a selected entry.
     */
    public static final int NO_SELECTION = ListModel.NO_SELECTION;

    /**
     * The look of lists.
     */
    public static final @NotNull StyleKey<WidgetSkin<ListBox>> SKIN = StyleKey.of("list-box-skin", ListBox::drawPlain);

    private static final float TEXT_INSET = 3;

    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull ListBox list, float x, float y) {
        Font font = theme.get(FONT);
        ListModel<String> model = list.model;
        int color = theme.getColor(list.isEnabled() ? TEXT_COLOR : DISABLED_TEXT_COLOR);
        float inset = FieldSkinUtils.getInset(theme, TEXT_INSET);
        int firstRow = model.getFirstRow();
        int lastRow = Math.min(model.getCount(), firstRow + list.getVisibleRowCount());
        float rowHeight = FieldSkinUtils.getRowHeight(theme);

        FieldSkinUtils.drawBackground(canvas, theme, x, y, list.getWidth(), list.getHeight());

        for (int row = firstRow; row < lastRow; row++) {
            float rowTop = y + (row - firstRow) * rowHeight;

            if (row == model.getSelection()) {
                FieldSkinUtils.drawSelection(canvas, theme, x, rowTop, list.getWidth(), rowHeight);
            }

            font.draw(canvas, model.getItem(row), x + inset, rowTop, color);
        }

        FieldSkinUtils.drawOutline(canvas, theme, x, y, list.getWidth(), list.getHeight(), list.isFocused());
    }


    private final @NotNull ListModel<String> model;

    /**
     * Creates an empty {@link ListBox} instance, its row height from its theme ({@link Widget#ROW_HEIGHT}).
     */
    public ListBox() {
        this.model = new ListModel<>();
    }

    /**
     * @return the height of one row in the list's theme ({@link FieldSkinUtils#getRowHeight(Theme)})
     */
    public final float getRowHeight() {
        return FieldSkinUtils.getRowHeight(this.getTheme());
    }

    /**
     * @return the entries in order, unmodifiable
     */
    public final @NotNull List<String> getEntries() {
        return this.model.getItems();
    }

    /**
     * Sets the entries and clears the selection.
     *
     * @param entries the entries in order, copied
     */
    public final void setEntries(@NotNull List<String> entries) {
        this.model.setItems(entries);
    }

    /**
     * @return the index of the selected entry, or {@link #NO_SELECTION}
     */
    public final int getSelection() {
        return this.model.getSelection();
    }

    /**
     * Sets the selected entry and scrolls it into view.
     *
     * @param selection the entry index, or {@link #NO_SELECTION}; an index that is not an entry's clears the selection
     */
    public final void setSelection(int selection) {
        this.model.select(selection, this.getVisibleRowCount());
    }

    /**
     * @return the index of the entry in the top row
     */
    public final int getFirstVisibleRow() {
        return this.model.getFirstRow();
    }

    /**
     * @return the number of whole rows the list shows, at least {@code 1}
     */
    public final int getVisibleRowCount() {
        return Math.max(1, (int) (this.getHeight() / this.getRowHeight()));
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
     * @return {@code false} always: the release reports what the press changed
     */
    @Override
    protected boolean onPressed(float x, float y) {
        int selection = this.model.getSelection();

        this.model.selectAt(y, this.getRowHeight(), this.getVisibleRowCount());
        this.reportChange(selection);

        return false;
    }

    /**
     * Called when the press of the widget is released, on the widget or elsewhere: the press selected already, so a release on the list reports
     * the change.
     *
     * @param x      the x relative to the widget
     * @param y      the y relative to the widget
     * @param inside {@code true} if the release lies on the widget (a press there would go to it), {@code false} if it lies elsewhere
     * @return {@code true} if an entry is selected, {@code false} otherwise
     */
    @Override
    protected boolean onReleased(float x, float y, boolean inside) {
        return this.model.getSelection() != NO_SELECTION;
    }

    /**
     * Activates the widget: a list reports no activation, so Enter reaches the layer's default widget.
     *
     * @return {@code false} always
     */
    @Override
    public boolean activate() {
        return false;
    }

    /**
     * Takes a key while the widget has the focus: Up and Down move the selection by one, from the first entry without a selection; Page Up,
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

    /**
     * Draws the widget itself through the theme's {@link #SKIN}.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        theme.get(SKIN).draw(canvas, theme, this, x, y);
    }
}
