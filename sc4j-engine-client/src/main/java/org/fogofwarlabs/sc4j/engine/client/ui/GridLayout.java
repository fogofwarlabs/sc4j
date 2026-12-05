package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Places the children in a grid of equal cells, row by row in child order: the container's inside less the padding is split into the columns
 * and rows with a gap between cells. Children beyond the cells get no room.
 */
public final class GridLayout implements Layout {
    private final int columns;
    private final int rows;

    private final float padding;
    private final float gap;

    /**
     * Creates a {@link GridLayout} instance.
     *
     * @param columns the number of columns
     * @param rows    the number of rows
     * @param padding the distance of the cells from the container's edges
     * @param gap     the distance between cells
     * @throws IllegalArgumentException if a count is not positive
     */
    public GridLayout(int columns, int rows, float padding, float gap) {
        if (columns <= 0 || rows <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid grid {0}x{1}", columns, rows);
        }

        this.columns = columns;
        this.rows    = rows;

        this.padding = padding;
        this.gap     = gap;
    }

    /**
     * @return the number of columns
     */
    public int getColumns() {
        return this.columns;
    }

    /**
     * @return the number of rows
     */
    public int getRows() {
        return this.rows;
    }

    /**
     * @return the number of cells
     */
    public int getCellCount() {
        return this.columns * this.rows;
    }


    /**
     * Sets the bounds of the container's children.
     *
     * @param container the container
     */
    @Override
    public void arrange(@NotNull Container container) {
        List<Widget> children = container.getChildren();

        for (int index = 0; index < children.size(); index++) {
            Widget child = children.get(index);

            if (index >= this.getCellCount()) {
                child.setBounds(0, 0, 0, 0);

                continue;
            }

            this.place(container, child, index % this.columns, index / this.columns);
        }
    }

    /**
     * Sets the bounds of a widget to one cell of the grid of a container, for a layout that places its children in cells of its choice, with
     * cells left empty.
     *
     * @param container the container whose inside the grid splits
     * @param child     the widget, a child of the container
     * @param column    the column of the cell from {@code 0}
     * @param row       the row of the cell from {@code 0}
     * @throws IllegalArgumentException if the cell is outside the grid
     */
    public void place(@NotNull Container container, @NotNull Widget child, int column, int row) {
        if (column < 0 || column >= this.columns || row < 0 || row >= this.rows) {
            throw Exceptions.newIllegalArgumentException("Cell {0}, {1} is outside the {2}x{3} grid", column, row, this.columns, this.rows);
        }

        float cellWidth = Math.max((container.getWidth() - 2 * this.padding - (this.columns - 1) * this.gap) / this.columns, 0);
        float cellHeight = Math.max((container.getHeight() - 2 * this.padding - (this.rows - 1) * this.gap) / this.rows, 0);

        child.setBounds(this.padding + column * (cellWidth + this.gap), this.padding + row * (cellHeight + this.gap), cellWidth, cellHeight);
    }
}
