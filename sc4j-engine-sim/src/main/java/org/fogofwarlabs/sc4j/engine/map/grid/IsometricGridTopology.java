package org.fogofwarlabs.sc4j.engine.map.grid;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.math.IntegerMathUtils;
import org.jetbrains.annotations.NotNull;

/**
 * Lays diamond cells over the world plane: an isometric map whose cells are diamonds of one width and height in world units (for example
 * {@code 64} by {@code 32}), so that the client can show the world plane as it is. The columns run down to the right and the rows down to the
 * left: cell {@code (0, 0)} is the top corner of the map, cell {@code (columnCount - 1, 0)} its right corner, cell {@code (0, rowCount - 1)} its
 * left corner. The map is a diamond itself; its world bounds are {@code (columnCount + rowCount) * cellWidth / 2} wide and
 * {@code (columnCount + rowCount) * cellHeight / 2} high, and the positions of the bounds outside the diamond lie in no cell of the grid.
 * <p>
 * The centre of cell {@code (column, row)} lies at x {@code rowCount * cellWidth / 2 + (column - row) * cellWidth / 2} and y
 * {@code (column + row + 1) * cellHeight / 2}. A position on the edge between two cells belongs to the cell with the higher column or row.
 * Every cell has eight neighbours, clockwise from the one up-right: the cells that share an edge (up-right, down-right, down-left, up-left)
 * and those that share a corner (right, down, left, up) in turn. Ring {@code d} around a cell holds the cells whose column and row differ by at
 * most {@code d}, one of them by exactly {@code d}, in the order of {@link SquareGridTopology}'s rings over the columns and rows. The corners of a
 * cell go clockwise from the top.
 */
public final class IsometricGridTopology implements GridTopology {
    private static final int HALF_DIVISOR = 2;

    private static final int CORNER_COUNT = 4;
    private static final int TOP_CORNER = 0;
    private static final int RIGHT_CORNER = 1;
    private static final int BOTTOM_CORNER = 2;

    private static void requireCorner(int corner) {
        if (corner < 0 || corner >= CORNER_COUNT) {
            throw Exceptions.newIndexOutOfBoundsException("A diamond cell has no corner {0}", corner);
        }
    }

    private final int cellWidth;
    private final int cellHeight;

    private final int columnCount;
    private final int rowCount;

    private final int originX;
    private final long cellArea;

    /**
     * Creates an {@link IsometricGridTopology} instance.
     *
     * @param cellWidth   the width of a diamond in world units, a positive even number
     * @param cellHeight  the height of a diamond in world units, a positive even number
     * @param columnCount the number of columns
     * @param rowCount    the number of rows
     * @throws IllegalArgumentException if a value is not positive or a cell side is odd
     */
    public IsometricGridTopology(int cellWidth, int cellHeight, int columnCount, int rowCount) {
        if (cellWidth <= 0 || cellHeight <= 0 || cellWidth % HALF_DIVISOR != 0 || cellHeight % HALF_DIVISOR != 0 ||
            columnCount <= 0 || rowCount <= 0) {
            throw Exceptions.newIllegalArgumentException(
                    "An isometric grid requires positive even cell sides and positive dimensions: {0}x{1}, {2} x {3}",
                    cellWidth, cellHeight, columnCount, rowCount
            );
        }

        this.cellWidth  = cellWidth;
        this.cellHeight = cellHeight;

        this.columnCount = columnCount;
        this.rowCount    = rowCount;

        this.originX  = rowCount * (cellWidth / HALF_DIVISOR);
        this.cellArea = (long) cellWidth * cellHeight;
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
        return this.cellWidth;
    }

    /**
     * @return the height of the bounds of one cell in world units
     */
    @Override
    public int getCellHeight() {
        return this.cellHeight;
    }

    /**
     * @return the width of the world plane the grid covers in world units
     */
    @Override
    public int getWorldWidth() {
        return (this.columnCount + this.rowCount) * (this.cellWidth / HALF_DIVISOR);
    }

    /**
     * @return the height of the world plane the grid covers in world units
     */
    @Override
    public int getWorldHeight() {
        return (this.columnCount + this.rowCount) * (this.cellHeight / HALF_DIVISOR);
    }


    /**
     * Creates the grid of the diamonds that divide every cell of this grid into equal diamonds, over the same world plane: cell
     * {@code (column, row)} of the created grid lies in cell {@code (column / divisions, row / divisions)} of this one.
     *
     * @param divisions the number of cells of the created grid along each edge of a cell of this one
     * @return the created {@link IsometricGridTopology} instance
     * @throws IllegalArgumentException if the divisions are not positive or the divided cell sides are not even
     */
    public @NotNull IsometricGridTopology subdivide(int divisions) {
        if (divisions <= 0 || this.cellWidth % (HALF_DIVISOR * divisions) != 0 || this.cellHeight % (HALF_DIVISOR * divisions) != 0) {
            throw Exceptions.newIllegalArgumentException("The cell of {0}x{1} cannot be divided into {2} even diamonds per edge.",
                                                         this.cellWidth, this.cellHeight, divisions);
        }

        return new IsometricGridTopology(this.cellWidth / divisions, this.cellHeight / divisions,
                                         this.columnCount * divisions, this.rowCount * divisions);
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
        long across = ((long) worldX - this.originX) * this.cellHeight;
        long down = (long) worldY * this.cellWidth;

        return (int) Math.floorDiv(down + across, this.cellArea);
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
        long across = ((long) worldX - this.originX) * this.cellHeight;
        long down = (long) worldY * this.cellWidth;

        return (int) Math.floorDiv(down - across, this.cellArea);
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
        return this.originX + (column - row) * (this.cellWidth / HALF_DIVISOR);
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
        return (column + row + 1) * (this.cellHeight / HALF_DIVISOR);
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
     * The centres of ring {@code d} lie on a diamond whose corners are {@code d} cell widths and {@code d} cell heights from the centre; its sides
     * lie {@code d * cellWidth * cellHeight / sqrt(cellWidth^2 + cellHeight^2)} from the centre, so the count is the distance divided by that
     * spacing, rounded up.
     *
     * @param worldDistance the distance in world units, at least {@code 0}
     * @return the number of rings beyond the cell itself
     */
    @Override
    public int getRingCount(int worldDistance) {
        long distance = Math.max(worldDistance, 0);
        long scaled = distance * distance * ((long) this.cellWidth * this.cellWidth + (long) this.cellHeight * this.cellHeight);
        long root = IntegerMathUtils.squareRoot(scaled);

        if (root * root < scaled) {
            root++;
        }

        return (int) Math.ceilDiv(root, this.cellArea);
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
     * @param corner the corner, {@code 0} up to {@link #getCornerCount()} excluded, clockwise from the top
     * @return the world x of the corner
     * @throws IndexOutOfBoundsException if the corner is outside its range
     */
    @Override
    public int getCornerX(int column, int row, int corner) {
        requireCorner(corner);

        int centerX = this.getCenterX(column, row);

        if (corner == TOP_CORNER || corner == BOTTOM_CORNER) {
            return centerX;
        }

        return corner == RIGHT_CORNER ? centerX + this.cellWidth / HALF_DIVISOR : centerX - this.cellWidth / HALF_DIVISOR;
    }

    /**
     * Reads the world y of a corner of a cell.
     *
     * @param column the column
     * @param row    the row
     * @param corner the corner, {@code 0} up to {@link #getCornerCount()} excluded, clockwise from the top
     * @return the world y of the corner
     * @throws IndexOutOfBoundsException if the corner is outside its range
     */
    @Override
    public int getCornerY(int column, int row, int corner) {
        requireCorner(corner);

        int centerY = this.getCenterY(column, row);

        if (corner == TOP_CORNER) {
            return centerY - this.cellHeight / HALF_DIVISOR;
        }

        return corner == BOTTOM_CORNER ? centerY + this.cellHeight / HALF_DIVISOR : centerY;
    }

    /**
     * Checks whether a cell overlaps a world rectangle: whether a world position of the rectangle lies in the cell or on its edge.
     * <p>
     * The diamond and the rectangle overlap when the point of the rectangle nearest to the cell's centre, measured along each axis apart, lies in
     * the diamond or on its edge.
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
        int centerX = this.getCenterX(column, row);
        int centerY = this.getCenterY(column, row);
        long horizontal = Math.abs((long) Math.clamp(centerX, left, right) - centerX);
        long vertical = Math.abs((long) Math.clamp(centerY, top, bottom) - centerY);

        return HALF_DIVISOR * (horizontal * this.cellHeight + vertical * this.cellWidth) <= this.cellArea;
    }
}
