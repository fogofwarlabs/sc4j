package org.fogofwarlabs.sc4j.engine.map.grid;

import org.jetbrains.annotations.NotNull;

/**
 * Describes how a grid of cells lies over the world plane of a map: cell counts, the cell that holds a world position, cell centers and
 * corners, and neighbours. World positions are integer world units with the origin at the top-left corner of the map, x to the right and y
 * downward. The engine has square ({@link SquareGridTopology}) and diamond ({@link IsometricGridTopology}) cells.
 * <p>
 * Cells are addressed by a column and a row from {@code 0}; a world position outside the map gives a column or row outside the grid
 * ({@link #contains}). Ring {@code 0} is a cell itself, ring {@code d} the cells {@code d} neighbour steps away, so walking the rings outward
 * ({@link #getRingCellCount}, {@link #getRingColumn}, {@link #getRingRow}) meets cells in order of their step distance. Queries are
 * deterministic, change nothing and allocate nothing.
 */
public interface GridTopology {
    /**
     * @return the number of columns
     */
    int getColumnCount();

    /**
     * @return the number of rows
     */
    int getRowCount();

    /**
     * @return the width of the bounds of one cell in world units
     */
    int getCellWidth();

    /**
     * @return the height of the bounds of one cell in world units
     */
    int getCellHeight();

    /**
     * @return the width of the world plane the grid covers in world units
     */
    int getWorldWidth();

    /**
     * @return the height of the world plane the grid covers in world units
     */
    int getWorldHeight();

    /**
     * Creates the grid of the same shape that divides every cell of this grid into equal cells over the same world plane: cell
     * {@code (column, row)} of the created grid lies in cell {@code (column / divisions, row / divisions)} of this one.
     *
     * @param divisions the number of cells of the created grid along each side of a cell of this one
     * @return the created grid
     * @throws IllegalArgumentException if the divisions are not positive or the cells of this grid cannot be divided into them
     */
    @NotNull GridTopology subdivide(int divisions);

    /**
     * Checks whether a cell belongs to the grid.
     *
     * @param column the column
     * @param row    the row
     * @return {@code true} if the cell lies inside the grid, {@code false} otherwise
     */
    boolean contains(int column, int row);

    /**
     * Finds the column of the cell that holds a world position.
     *
     * @param worldX the world x
     * @param worldY the world y
     * @return the column, outside the grid if the position lies outside the map
     */
    int findColumn(int worldX, int worldY);

    /**
     * Finds the row of the cell that holds a world position.
     *
     * @param worldX the world x
     * @param worldY the world y
     * @return the row, outside the grid if the position lies outside the map
     */
    int findRow(int worldX, int worldY);

    /**
     * Reads the world x of a cell's center.
     *
     * @param column the column
     * @param row    the row
     * @return the world x of the center
     */
    int getCenterX(int column, int row);

    /**
     * Reads the world y of a cell's center.
     *
     * @param column the column
     * @param row    the row
     * @return the world y of the center
     */
    int getCenterY(int column, int row);

    /**
     * @return the number of neighbours of every cell, counting neighbours outside the grid
     */
    int getNeighbourCount();

    /**
     * Reads the column of a neighbour of a cell.
     *
     * @param column    the column of the cell
     * @param row       the row of the cell
     * @param neighbour the neighbour, {@code 0} up to {@link #getNeighbourCount()} excluded, in the topology's clockwise order
     * @return the neighbour's column, possibly outside the grid
     * @throws IndexOutOfBoundsException if the neighbour is outside its range
     */
    int getNeighbourColumn(int column, int row, int neighbour);

    /**
     * Reads the row of a neighbour of a cell.
     *
     * @param column    the column of the cell
     * @param row       the row of the cell
     * @param neighbour the neighbour, {@code 0} up to {@link #getNeighbourCount()} excluded, in the topology's clockwise order
     * @return the neighbour's row, possibly outside the grid
     * @throws IndexOutOfBoundsException if the neighbour is outside its range
     */
    int getNeighbourRow(int column, int row, int neighbour);

    /**
     * Counts the cells on a ring around a cell, those outside the grid included.
     *
     * @param distance the ring, {@code 0} for the cell itself
     * @return the number of cells on the ring
     * @throws IllegalArgumentException if the ring is negative
     */
    int getRingCellCount(int distance);

    /**
     * Reads the column of a cell on a ring around a cell.
     *
     * @param column   the column of the center cell
     * @param row      the row of the center cell
     * @param distance the ring, {@code 0} for the cell itself
     * @param index    the cell of the ring, {@code 0} up to {@link #getRingCellCount} excluded, in the topology's ring order
     * @return the column, possibly outside the grid
     * @throws IndexOutOfBoundsException if the ring or the index is outside its range
     */
    int getRingColumn(int column, int row, int distance, int index);

    /**
     * Reads the row of a cell on a ring around a cell.
     *
     * @param column   the column of the center cell
     * @param row      the row of the center cell
     * @param distance the ring, {@code 0} for the cell itself
     * @param index    the cell of the ring, {@code 0} up to {@link #getRingCellCount} excluded, in the topology's ring order
     * @return the row, possibly outside the grid
     * @throws IndexOutOfBoundsException if the ring or the index is outside its range
     */
    int getRingRow(int column, int row, int distance, int index);

    /**
     * Counts the rings around a cell that hold every cell whose center lies within a world distance of the cell's center.
     *
     * @param worldDistance the distance in world units, at least {@code 0}
     * @return the number of rings beyond the cell itself
     */
    int getRingCount(int worldDistance);

    /**
     * @return the number of corners of every cell
     */
    int getCornerCount();

    /**
     * Reads the world x of a corner of a cell.
     *
     * @param column the column
     * @param row    the row
     * @param corner the corner, {@code 0} up to {@link #getCornerCount()} excluded, clockwise
     * @return the world x of the corner
     * @throws IndexOutOfBoundsException if the corner is outside its range
     */
    int getCornerX(int column, int row, int corner);

    /**
     * Reads the world y of a corner of a cell.
     *
     * @param column the column
     * @param row    the row
     * @param corner the corner, {@code 0} up to {@link #getCornerCount()} excluded, clockwise
     * @return the world y of the corner
     * @throws IndexOutOfBoundsException if the corner is outside its range
     */
    int getCornerY(int column, int row, int corner);

    /**
     * Checks whether a cell overlaps a world rectangle, edges included.
     *
     * @param column the column
     * @param row    the row
     * @param left   the left edge of the rectangle, inclusive
     * @param top    the top edge, inclusive
     * @param right  the right edge, inclusive
     * @param bottom the bottom edge, inclusive
     * @return {@code true} if the cell overlaps the rectangle, {@code false} otherwise
     */
    boolean overlaps(int column, int row, int left, int top, int right, int bottom);
}
