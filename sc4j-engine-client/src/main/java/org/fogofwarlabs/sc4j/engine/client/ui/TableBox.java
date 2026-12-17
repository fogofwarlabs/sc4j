package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextCutUtils;
import org.fogofwarlabs.sc4j.engine.client.ui.model.ListModel;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.net.LatencyClass;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Lists rows of columns to select one from: an optional header row, then one {@link TableRow} per row of a fixed height, each column clipped to
 * its share of the width. A table that shows latencies draws five bars at the right of each row with a latency: good lights five in green, fair
 * three in yellow and poor one in red; the other bars take the frame colour. An unknown latency draws no bars.
 * <p>
 * The rows are a {@link ListModel}: a press selects the row under it, the navigation keys move the selection as in a {@link ListBox} and the
 * wheel scrolls. A moved selection is scrolled into view.
 */
public final class TableBox extends Widget {
    /**
     * The selection of a table without a selected row.
     */
    public static final int NO_SELECTION = ListModel.NO_SELECTION;

    private static final float TEXT_INSET = 3;

    private static final int BAR_COUNT = 5;
    private static final float BAR_WIDTH = 3;
    private static final float BAR_GAP = 1;
    private static final float BARS_MARGIN = 4;
    private static final float BAR_LOWEST_SHARE = 0.3f;
    private static final float BAR_HIGHEST_SHARE = 0.75f;

    private static final float HALF = 2;
    private static final int BOTH_SIDES = 2;

    private static final int GOOD_BARS = 5;
    private static final int FAIR_BARS = 3;
    private static final int POOR_BARS = 1;

    private static final int GOOD_COLOR = 0x48C848FF;
    private static final int FAIR_COLOR = 0xE8C040FF;
    private static final int POOR_COLOR = 0xE04848FF;

    private final int rowHeight;
    private final float @NotNull [] columnShares;
    private final @NotNull List<@NotNull String> headers;
    private final boolean latencyShown;

    private final @NotNull ListModel<TableRow> rows;

    private final @NotNull StringBuilder shownCell;

    /**
     * Creates an empty {@link TableBox} instance.
     *
     * @param rowHeight    the height of one row, at least {@code 1}
     * @param columnShares the share of each column of the width left of the latency bars, in order, summing to at most {@code 1}
     * @param headers      the header texts of the columns, or an empty list for a table without a header row
     * @param latencyShown whether the rows' latency bars show at the right
     */
    public TableBox(int rowHeight, float @NotNull [] columnShares, @NotNull List<@NotNull String> headers, boolean latencyShown) {
        this.rowHeight    = rowHeight;
        this.columnShares = columnShares.clone();
        this.headers      = List.copyOf(headers);
        this.latencyShown = latencyShown;

        this.rows = new ListModel<>();

        this.shownCell = new StringBuilder();
    }

    /**
     * @return the rows in order, a copy
     */
    public @NotNull List<@NotNull TableRow> getRows() {
        return List.copyOf(this.rows.getItems());
    }

    /**
     * Sets the rows; the selection and the scrolled position stay where they are, within the new rows.
     *
     * @param rows the rows in order, copied
     */
    public void setRows(@NotNull List<@NotNull TableRow> rows) {
        int selection = this.rows.getSelection();
        int firstRow = this.rows.getFirstRow();
        int visibleRows = this.getVisibleRowCount();

        this.rows.setItems(rows);
        this.rows.scrollTo(firstRow, visibleRows);
        this.rows.select(selection == NO_SELECTION ? NO_SELECTION : Math.min(selection, rows.size() - 1), visibleRows);
    }

    /**
     * @return the index of the selected row, or {@link #NO_SELECTION}
     */
    public int getSelection() {
        return this.rows.getSelection();
    }

    /**
     * Sets the selected row and scrolls it into view.
     *
     * @param selection the row index, or {@link #NO_SELECTION}; an index that is not a row's clears the selection
     */
    public void setSelection(int selection) {
        this.rows.select(selection, this.getVisibleRowCount());
    }

    /**
     * @return the number of whole rows the table shows below its header, at least {@code 1}
     */
    public int getVisibleRowCount() {
        return Math.max(1, (int) (this.getHeight() - this.getHeaderHeight()) / this.rowHeight);
    }

    /**
     * @return {@code true} always: a table takes presses
     */
    @Override
    public boolean isPressable() {
        return true;
    }

    /**
     * @return {@code true} always: a table takes the focus
     */
    @Override
    public boolean isFocusable() {
        return true;
    }

    private int getHeaderHeight() {
        return this.headers.isEmpty() ? 0 : this.rowHeight;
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
        this.rows.selectAt(y - this.getHeaderHeight(), this.rowHeight, this.getVisibleRowCount());

        return false;
    }

    /**
     * Called when the press of the widget is released, on the widget or elsewhere: the press selected already.
     *
     * @param x      the x relative to the widget
     * @param y      the y relative to the widget
     * @param inside {@code true} if the release lies on the widget (a press there would go to it), {@code false} if it lies elsewhere
     * @return {@code true} if a row is selected, {@code false} otherwise
     */
    @Override
    protected boolean onReleased(float x, float y, boolean inside) {
        return this.rows.getSelection() != NO_SELECTION;
    }

    /**
     * Activates the widget: a table reports no activation.
     *
     * @return {@code false} always
     */
    @Override
    public boolean activate() {
        return false;
    }

    /**
     * Takes a key while the widget has the focus: Up and Down move the selection by one, from the first row without a selection;
     * Page Up, Page Down, Home and End move it as {@link ListModel#moveSelection} does.
     *
     * @param key the key
     * @return {@code true} if the widget used the key, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleKey(@NotNull UiKey key) {
        switch (key) {
            case UP, DOWN -> this.rows.step(key == UiKey.DOWN, this.getVisibleRowCount());
            case HOME, END, PAGE_UP, PAGE_DOWN -> this.rows.moveSelection(key, this.getVisibleRowCount());
            default -> {
                return false;
            }
        }

        return true;
    }

    /**
     * Takes wheel steps while the widget is hovered or focused: scrolls the rows.
     *
     * @param steps the steps, positive toward the end
     * @return {@code true} always
     */
    @Override
    public boolean handleWheel(int steps) {
        this.rows.scrollTo(this.rows.getFirstRow() + steps, this.getVisibleRowCount());

        return true;
    }

    /**
     * Draws the widget itself, without its children.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        float width = this.getWidth();
        float height = this.getHeight();
        float columnsWidth = this.latencyShown ? width - BARS_MARGIN * HALF - BAR_COUNT * (BAR_WIDTH + BAR_GAP) : width;
        float rowsTop = y + this.getHeaderHeight();
        int firstRow = this.rows.getFirstRow();
        int lastRow = Math.min(this.rows.getCount(), firstRow + this.getVisibleRowCount());

        FieldSkinUtils.drawBackground(canvas, theme, x, y, width, height);

        if (!this.headers.isEmpty()) {
            this.drawCells(canvas, theme, this.headers, theme.getColor(HIGHLIGHT_TEXT_COLOR), x, y, columnsWidth);
            canvas.fillRectangle(x, rowsTop - theme.getSize(FRAME_THICKNESS), width, theme.getSize(FRAME_THICKNESS), theme.getColor(FRAME_COLOR));
        }

        for (int row = firstRow; row < lastRow; row++) {
            TableRow shown = this.rows.getItem(row);
            float rowTop = rowsTop + (row - firstRow) * this.rowHeight;
            int color = this.isEnabled() ? shown.getColor() : theme.getColor(DISABLED_TEXT_COLOR);
            LatencyClass latency = shown.getLatency();

            if (row == this.rows.getSelection()) {
                FieldSkinUtils.drawSelection(canvas, theme, x, rowTop, width, this.rowHeight);
            }

            this.drawCells(canvas, theme, shown.getCells(), color, x, rowTop, columnsWidth);

            if (this.latencyShown && latency != null) {
                this.drawBars(canvas, theme, latency, x + columnsWidth + BARS_MARGIN, rowTop);
            }
        }

        FieldSkinUtils.drawOutline(canvas, theme, x, y, width, height, this.isFocused());
    }

    /**
     * Draws the cells of one row, each in its column; a text wider than its column is cut to the part that fits before
     * {@value TextCutUtils#CUT_MARK}.
     *
     * @param canvas       the canvas that draws
     * @param theme        the theme
     * @param cells        the texts of the columns in order
     * @param color        the packed text colour
     * @param x            the table's left edge on the canvas
     * @param top          the row's top edge on the canvas
     * @param columnsWidth the width the columns share
     */
    private void drawCells(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull List<@NotNull String> cells, int color,
                           float x, float top, float columnsWidth) {
        Font font = theme.get(FONT);
        StringBuilder shown = this.shownCell;
        float inset = Math.max(TEXT_INSET, theme.getSize(FIELD_PADDING));
        float left = x;
        float textTop = top + (this.rowHeight - font.getLineHeight()) / HALF;

        for (int column = 0; column < this.columnShares.length && column < cells.size(); column++) {
            float columnWidth = columnsWidth * this.columnShares[column];
            float room = columnWidth - (column == 0 ? BOTH_SIDES * inset : inset + TEXT_INSET);
            String cell = cells.get(column);
            float textLeft = left + (column == 0 ? inset : TEXT_INSET);

            shown.setLength(0);
            shown.append(cell);
            TextCutUtils.cut(font, shown, room);

            canvas.setClip((int) textLeft, (int) top, (int) Math.max(room, 0), this.rowHeight);
            font.draw(canvas, shown, textLeft, textTop, color);
            left += columnWidth;
        }

        canvas.setClip(0, 0, -1, -1);
    }

    private void drawBars(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull LatencyClass latency, float left, float top) {
        int lit;
        int color;

        switch (latency) {
            case GOOD -> {
                lit   = GOOD_BARS;
                color = GOOD_COLOR;
            }
            case FAIR -> {
                lit   = FAIR_BARS;
                color = FAIR_COLOR;
            }
            case POOR -> {
                lit   = POOR_BARS;
                color = POOR_COLOR;
            }
            default -> {
                return;
            }
        }

        float bottom = top + this.rowHeight * BAR_HIGHEST_SHARE + (this.rowHeight * (1 - BAR_HIGHEST_SHARE)) / HALF;
        float step = this.rowHeight * (BAR_HIGHEST_SHARE - BAR_LOWEST_SHARE) / (BAR_COUNT - 1);

        for (int bar = 0; bar < BAR_COUNT; bar++) {
            float barHeight = this.rowHeight * BAR_LOWEST_SHARE + bar * step;

            canvas.fillRectangle(left + bar * (BAR_WIDTH + BAR_GAP), bottom - barHeight, BAR_WIDTH, barHeight,
                                 bar < lit ? color : theme.getColor(FRAME_COLOR));
        }
    }
}
