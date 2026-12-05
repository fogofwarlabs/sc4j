package org.fogofwarlabs.sc4j.engine.map.grid;

import org.jetbrains.annotations.NotNull;

/**
 * Holds the columns and rows of a grid around a world rectangle: the smallest and largest column and row of the cells that hold the rectangle's
 * four corners, limited to the grid. Every cell of the grid that overlaps the rectangle lies in the range, whatever the cell shape; for square
 * cells the range is exactly those cells, for other shapes {@link GridTopology#overlaps} tells the cells of the range that overlap it. A caller
 * keeps one range and sets it per query ({@link #set}), so the range allocates nothing.
 * {@snippet :
 * range.set(grid, left, top, right, bottom);
 *
 * for (int row = range.getFirstRow(); row <= range.getLastRow(); row++) {
 *     for (int column = range.getFirstColumn(); column <= range.getLastColumn(); column++) {
 *         if (grid.overlaps(column, row, left, top, right, bottom)) {
 *             // A cell under the rectangle.
 *         }
 *     }
 * }
 *}
 */
public final class CellRange {
    private int firstColumn;
    private int lastColumn;
    private int firstRow;
    private int lastRow;

    /**
     * Creates a {@link CellRange} instance without cells.
     */
    public CellRange() {
        this.firstColumn = 0;
        this.lastColumn  = -1;
        this.firstRow    = 0;
        this.lastRow     = -1;
    }

    /**
     * @return the first column of the range
     */
    public int getFirstColumn() {
        return this.firstColumn;
    }

    /**
     * @return the last column of the range, below the first one if the range is empty
     */
    public int getLastColumn() {
        return this.lastColumn;
    }

    /**
     * @return the first row of the range
     */
    public int getFirstRow() {
        return this.firstRow;
    }

    /**
     * @return the last row of the range, below the first one if the range is empty
     */
    public int getLastRow() {
        return this.lastRow;
    }

    /**
     * @return {@code true} if the range holds no cell, {@code false} otherwise
     */
    public boolean isEmpty() {
        return this.lastColumn < this.firstColumn || this.lastRow < this.firstRow;
    }


    /**
     * Sets the range to the cells of a grid around a world rectangle.
     *
     * @param grid   the grid
     * @param left   the left edge of the rectangle, inclusive
     * @param top    the top edge, inclusive
     * @param right  the right edge, inclusive
     * @param bottom the bottom edge, inclusive
     */
    public void set(@NotNull GridTopology grid, int left, int top, int right, int bottom) {
        int topLeftColumn = grid.findColumn(left, top);
        int topRightColumn = grid.findColumn(right, top);
        int bottomLeftColumn = grid.findColumn(left, bottom);
        int bottomRightColumn = grid.findColumn(right, bottom);
        int topLeftRow = grid.findRow(left, top);
        int topRightRow = grid.findRow(right, top);
        int bottomLeftRow = grid.findRow(left, bottom);
        int bottomRightRow = grid.findRow(right, bottom);

        this.firstColumn = Math.max(Math.min(Math.min(topLeftColumn, topRightColumn), Math.min(bottomLeftColumn, bottomRightColumn)), 0);
        this.lastColumn  = Math.min(Math.max(Math.max(topLeftColumn, topRightColumn), Math.max(bottomLeftColumn, bottomRightColumn)),
                                    grid.getColumnCount() - 1);
        this.firstRow    = Math.max(Math.min(Math.min(topLeftRow, topRightRow), Math.min(bottomLeftRow, bottomRightRow)), 0);
        this.lastRow     = Math.min(Math.max(Math.max(topLeftRow, topRightRow), Math.max(bottomLeftRow, bottomRightRow)), grid.getRowCount() - 1);
    }
}
