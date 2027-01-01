package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextCutUtils;
import org.fogofwarlabs.sc4j.engine.client.ui.model.ListModel;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.net.LatencyClass;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Lists rows of columns to select one from ({@link ListWidget}): an optional header row, then one {@link TableRow} per row, each column clipped to
 * its share of the width. A table that shows latencies draws five bars at the right of each row with a latency: good lights five in green, fair
 * three in yellow and poor one in red; the other bars take the frame colour. An unknown latency draws no bars.
 */
public final class TableBox extends ListWidget<TableRow> {
    /**
     * The least distance of a table's texts from its edges, and the distance of a column's text from the column's left edge; a larger field
     * padding wins at the edges.
     */
    public static final @NotNull StyleKey<Float> TEXT_INSET = StyleKey.of("table-box-text-inset", 3f);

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

        this.shownCell = new StringBuilder();
    }

    /**
     * @return the height of one row
     */
    @Override
    public float getRowHeight() {
        return this.rowHeight;
    }

    /**
     * @return the height of the header row, {@code 0} without one
     */
    @Override
    protected float getRowsTop() {
        return this.headers.isEmpty() ? 0 : this.rowHeight;
    }

    /**
     * @return the rows in order, a copy
     */
    public @NotNull List<@NotNull TableRow> getRows() {
        return List.copyOf(this.getModel().getItems());
    }

    /**
     * Sets the rows; the selection and the scrolled position stay where they are, within the new rows.
     *
     * @param rows the rows in order, copied
     */
    public void setRows(@NotNull List<@NotNull TableRow> rows) {
        ListModel<TableRow> model = this.getModel();
        int selection = model.getSelection();
        int firstRow = model.getFirstRow();
        int visibleRows = this.getVisibleRowCount();

        model.setItems(rows);
        model.scrollTo(firstRow, visibleRows);
        model.select(selection == NO_SELECTION ? NO_SELECTION : Math.min(selection, rows.size() - 1), visibleRows);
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
        ListModel<TableRow> model = this.getModel();
        float width = this.getWidth();
        float height = this.getHeight();
        float columnsWidth = this.latencyShown ? width - BARS_MARGIN * HALF - BAR_COUNT * (BAR_WIDTH + BAR_GAP) : width;
        float rowsTop = y + this.getRowsTop();
        int firstRow = model.getFirstRow();
        int lastRow = Math.min(model.getCount(), firstRow + this.getVisibleRowCount());

        FieldSkinUtils.drawBackground(canvas, theme, x, y, width, height);

        if (!this.headers.isEmpty()) {
            this.drawCells(canvas, theme, this.headers, theme.getColor(HIGHLIGHT_TEXT_COLOR), x, y, columnsWidth);
        }

        for (int row = firstRow; row < lastRow; row++) {
            TableRow shown = model.getItem(row);
            float rowTop = rowsTop + (row - firstRow) * this.rowHeight;
            int color = this.isEnabled() ? shown.getColor() : theme.getColor(DISABLED_TEXT_COLOR);
            LatencyClass latency = shown.findLatency();

            if (row == model.getSelection()) {
                FieldSkinUtils.drawSelection(canvas, theme, x, rowTop, width, this.rowHeight);
            }

            this.drawCells(canvas, theme, shown.getCells(), color, x, rowTop, columnsWidth);

            if (this.latencyShown && latency != null) {
                this.drawBars(canvas, theme, latency, x + columnsWidth + BARS_MARGIN, rowTop);
            }
        }

        if (!this.headers.isEmpty()) {
            float thickness = theme.getSize(FRAME_THICKNESS);

            FieldSkinUtils.drawLine(canvas, x, rowsTop - thickness, width, thickness, theme.getColor(FRAME_COLOR));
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
        float columnInset = theme.getSize(TEXT_INSET);
        float inset = FieldSkinUtils.getInset(theme, columnInset);
        float left = x;
        float textTop = top + (this.rowHeight - font.getLineHeight()) / HALF;

        for (int column = 0; column < this.columnShares.length && column < cells.size(); column++) {
            float columnWidth = columnsWidth * this.columnShares[column];
            float room = columnWidth - (column == 0 ? BOTH_SIDES * inset : inset + columnInset);
            String cell = cells.get(column);
            float textLeft = left + (column == 0 ? inset : columnInset);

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
