package org.fogofwarlabs.sc4j.engine.map.grid;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Lays square cells of one size in rows over the world plane. Cell {@code (column, row)} covers the world positions from {@code column * cellSize}
 * and {@code row * cellSize} up to the next cell; its centre lies {@code cellSize / 2} further. Every cell has eight neighbours, clockwise from the
 * one above: up, up-right, right, down-right, down, down-left, left, up-left. Ring {@code d} around a cell is the square of the cells {@code d}
 * columns or rows away: its top row left to right, its bottom row left to right, then for every row between them the left and the right cell.
 * The corners of a cell go clockwise from the top left.
 */
public final class SquareGridTopology implements GridTopology {
    private static final int CENTER_DIVISOR = 2;

    private static final int CORNER_COUNT = 4;
    private static final int TOP_RIGHT_CORNER = 1;
    private static final int BOTTOM_RIGHT_CORNER = 2;
    private static final int BOTTOM_LEFT_CORNER = 3;

    private static void requireCorner(int corner) {
        if (corner < 0 || corner >= CORNER_COUNT) {
            throw Exceptions.newIndexOutOfBoundsException("A square cell has no corner {0}", corner);
        }
    }

    private final int cellSize;
    private final int columnCount;
    private final int rowCount;

    /**
     * Creates a {@link SquareGridTopology} instance.
     *
     * @param cellSize    the side of a cell in world units
     * @param columnCount the number of columns
     * @param rowCount    the number of rows
     * @throws IllegalArgumentException if a value is not positive
     */
    public SquareGridTopology(int cellSize, int columnCount, int rowCount) {
        if (cellSize <= 0 || columnCount <= 0 || rowCount <= 0) {
            throw Exceptions.newIllegalArgumentException("A square grid requires a positive cell size and dimensions: {0}, {1} x {2}",
                                                         cellSize, columnCount, rowCount);
        }

        this.cellSize    = cellSize;
        this.columnCount = columnCount;
        this.rowCount    = rowCount;
    }

    /**
     * @return the side of a cell in world units
     */
    public int getCellSize() {
        return this.cellSize;
    }

    /**
     * @return the number of columns
     */
    @Override
    public int getColumnCount() {
        return this.columnCount;
    }

    /**
     * @return the number of rows
     */
    @Override
    public int getRowCount() {
        return this.rowCount;
    }

    /**
     * @return the width of the bounds of one cell in world units
     */
    @Override
    public int getCellWidth() {
        return this.cellSize;
    }

    /**
     * @return the height of the bounds of one cell in world units
     */
    @Override
    public int getCellHeight() {
        return this.cellSize;
    }

    /**
     * @return the width of the world plane the grid covers in world units
     */
    @Override
    public int getWorldWidth() {
        return this.columnCount * this.cellSize;
    }

    /**
     * @return the height of the world plane the grid covers in world units
     */
    @Override
    public int getWorldHeight() {
        return this.rowCount * this.cellSize;
    }


    /**
     * Creates the grid of the cells that divide every cell of this grid into equal squares, over the same world plane: cell {@code (column, row)}
     * of the created grid lies in cell {@code (column / divisions, row / divisions)} of this one.
     *
     * @param divisions the number of cells of the created grid along each side of a cell of this one
     * @return the created {@link SquareGridTopology} instance
     * @throws IllegalArgumentException if the divisions are not positive or do not divide the cell size
     */
    public @NotNull SquareGridTopology subdivide(int divisions) {
        if (divisions <= 0 || this.cellSize % divisions != 0) {
            throw Exceptions.newIllegalArgumentException("The cell size {0} cannot be divided into {1} cells.", this.cellSize, divisions);
        }

        return new SquareGridTopology(this.cellSize / divisions, this.columnCount * divisions, this.rowCount * divisions);
    }

    /**
     * Checks whether a cell belongs to the grid.
     *
     * @param column the column
     * @param row    the row
     * @return {@code true} if the cell lies inside the grid, {@code false} otherwise
     */
    @Override
    public boolean contains(int column, int row) {
        return column >= 0 && column < this.columnCount && row >= 0 && row < this.rowCount;
    }

    /**
     * Finds the column of the cell that holds a world position.
     *
     * @param worldX the world x
     * @param worldY the world y
     * @return the column, outside the grid if the position lies outside the map
     */
    @Override
    public int findColumn(int worldX, int worldY) {
        return Math.floorDiv(worldX, this.cellSize);
    }

    /**
     * Finds the row of the cell that holds a world position.
     *
     * @param worldX the world x
     * @param worldY the world y
     * @return the row, outside the grid if the position lies outside the map
     */
    @Override
    public int findRow(int worldX, int worldY) {
        return Math.floorDiv(worldY, this.cellSize);
    }

    /**
     * Reads the world x of a cell's centre.
     *
     * @param column the column
     * @param row    the row
     * @return the world x of the centre
     */
    @Override
    public int getCenterX(int column, int row) {
        return column * this.cellSize + this.cellSize / CENTER_DIVISOR;
    }

    /**
     * Reads the world y of a cell's centre.
     *
     * @param column the column
     * @param row    the row
     * @return the world y of the centre
     */
    @Override
    public int getCenterY(int column, int row) {
        return row * this.cellSize + this.cellSize / CENTER_DIVISOR;
    }

    /**
     * @return the number of neighbours of every cell, counting neighbours outside the grid
     */
    @Override
    public int getNeighbourCount() {
        return LatticeUtils.NEIGHBOUR_COUNT;
    }

    /**
     * Reads the column of a neighbour of a cell.
     *
     * @param column    the column of the cell
     * @param row       the row of the cell
     * @param neighbour the neighbour, {@code 0} up to {@link #getNeighbourCount()} excluded, in the topology's clockwise order
     * @return the neighbour's column, possibly outside the grid
     * @throws IndexOutOfBoundsException if the neighbour is outside its range
     */
    @Override
    public int getNeighbourColumn(int column, int row, int neighbour) {
        return column + LatticeUtils.getNeighbourColumnOffset(neighbour);
    }

    /**
     * Reads the row of a neighbour of a cell.
     *
     * @param column    the column of the cell
     * @param row       the row of the cell
     * @param neighbour the neighbour, {@code 0} up to {@link #getNeighbourCount()} excluded, in the topology's clockwise order
     * @return the neighbour's row, possibly outside the grid
     * @throws IndexOutOfBoundsException if the neighbour is outside its range
     */
    @Override
    public int getNeighbourRow(int column, int row, int neighbour) {
        return row + LatticeUtils.getNeighbourRowOffset(neighbour);
    }

    /**
     * Counts the cells on a ring around a cell, those outside the grid included.
     *
     * @param distance the ring, {@code 0} for the cell itself
     * @return the number of cells on the ring
     * @throws IllegalArgumentException if the ring is negative
     */
    @Override
    public int getRingCellCount(int distance) {
        return LatticeUtils.getRingCellCount(distance);
    }

    /**
     * Reads the column of a cell on a ring around a cell.
     *
     * @param column   the column of the centre cell
     * @param row      the row of the centre cell
     * @param distance the ring, {@code 0} for the cell itself
     * @param index    the cell of the ring, {@code 0} up to {@link #getRingCellCount} excluded, in the topology's ring order
     * @return the column, possibly outside the grid
     * @throws IndexOutOfBoundsException if the ring or the index is outside its range
     */
    @Override
    public int getRingColumn(int column, int row, int distance, int index) {
        return column + LatticeUtils.getRingColumnOffset(distance, index);
    }

    /**
     * Reads the row of a cell on a ring around a cell.
     *
     * @param column   the column of the centre cell
     * @param row      the row of the centre cell
     * @param distance the ring, {@code 0} for the cell itself
     * @param index    the cell of the ring, {@code 0} up to {@link #getRingCellCount} excluded, in the topology's ring order
     * @return the row, possibly outside the grid
     * @throws IndexOutOfBoundsException if the ring or the index is outside its range
     */
    @Override
    public int getRingRow(int column, int row, int distance, int index) {
        return row + LatticeUtils.getRingRowOffset(distance, index);
    }

    /**
     * Counts the rings around a cell that hold every cell whose centre lies within a world distance of the cell's centre: a search that walks
     * that many rings outward meets every cell within the distance.
     * <p>
     * Ring {@code d} lies at least {@code d} cell sizes from the centre, so the count is the distance divided by the cell size, rounded up.
     *
     * @param worldDistance the distance in world units, at least {@code 0}
     * @return the number of rings beyond the cell itself
     */
    @Override
    public int getRingCount(int worldDistance) {
        return Math.ceilDiv(Math.max(worldDistance, 0), this.cellSize);
    }

    /**
     * @return the number of corners of every cell
     */
    @Override
    public int getCornerCount() {
        return CORNER_COUNT;
    }

    /**
     * Reads the world x of a corner of a cell.
     *
     * @param column the column
     * @param row    the row
     * @param corner the corner, {@code 0} up to {@link #getCornerCount()} excluded, clockwise from the top left
     * @return the world x of the corner
     * @throws IndexOutOfBoundsException if the corner is outside its range
     */
    @Override
    public int getCornerX(int column, int row, int corner) {
        requireCorner(corner);

        return corner == TOP_RIGHT_CORNER || corner == BOTTOM_RIGHT_CORNER ? (column + 1) * this.cellSize : column * this.cellSize;
    }

    /**
     * Reads the world y of a corner of a cell.
     *
     * @param column the column
     * @param row    the row
     * @param corner the corner, {@code 0} up to {@link #getCornerCount()} excluded, clockwise from the top left
     * @return the world y of the corner
     * @throws IndexOutOfBoundsException if the corner is outside its range
     */
    @Override
    public int getCornerY(int column, int row, int corner) {
        requireCorner(corner);

        return corner == BOTTOM_RIGHT_CORNER || corner == BOTTOM_LEFT_CORNER ? (row + 1) * this.cellSize : row * this.cellSize;
    }

    /**
     * Checks whether a cell overlaps a world rectangle: whether a world position of the rectangle lies in the cell or on its edge.
     *
     * @param column the column
     * @param row    the row
     * @param left   the left edge of the rectangle, inclusive
     * @param top    the top edge, inclusive
     * @param right  the right edge, inclusive
     * @param bottom the bottom edge, inclusive
     * @return {@code true} if the cell overlaps the rectangle, {@code false} otherwise
     */
    @Override
    public boolean overlaps(int column, int row, int left, int top, int right, int bottom) {
        long cellLeft = (long) column * this.cellSize;
        long cellTop = (long) row * this.cellSize;

        return cellLeft <= right && cellLeft + this.cellSize > left && cellTop <= bottom && cellTop + this.cellSize > top;
    }
}
