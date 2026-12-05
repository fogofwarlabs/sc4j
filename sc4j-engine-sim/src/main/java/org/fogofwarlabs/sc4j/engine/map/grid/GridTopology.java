package org.fogofwarlabs.sc4j.engine.map.grid;

/**
 * Describes how a grid of cells lies over the world plane of a map: how many cells it has, which cell holds a world position, where a cell's
 * centre lies and which cells neighbour a cell. The simulation's world positions are integer world units with the origin at the top-left corner
 * of the map, x to the right and y downward; how the client shows that plane on the screen is a separate concern of the client's world
 * projection. The map owns its topology ({@link org.fogofwarlabs.sc4j.engine.map.MapModel#getTopology()}); the systems read it from the map and
 * never create one. The engine has square cells ({@link SquareGridTopology}) and diamond cells ({@link IsometricGridTopology}); the interface
 * leaves room for other layouts (hexagonal cells in staggered rows, for example), whose cell lookup depends on both coordinates.
 * <p>
 * Cells are addressed by a column and a row from {@code 0}; a lookup of a world position outside the map gives a column or row outside the
 * grid, which {@link #contains} rejects. The cells around a cell lie on rings: ring {@code 0} is the cell itself, ring {@code d} the cells
 * {@code d} neighbour steps away in the topology's own measure, so a search that walks the rings outward ({@link #getRingCellCount},
 * {@link #getRingColumn}, {@link #getRingRow}) meets the cells in order of their distance in steps, whatever the cell shape. Every query is a
 * plain computation: it changes nothing and allocates nothing, so the simulation can use it in deterministic code.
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
     * Reads the world x of a cell's centre.
     *
     * @param column the column
     * @param row    the row
     * @return the world x of the centre
     */
    int getCenterX(int column, int row);

    /**
     * Reads the world y of a cell's centre.
     *
     * @param column the column
     * @param row    the row
     * @return the world y of the centre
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
     * @param column   the column of the centre cell
     * @param row      the row of the centre cell
     * @param distance the ring, {@code 0} for the cell itself
     * @param index    the cell of the ring, {@code 0} up to {@link #getRingCellCount} excluded, in the topology's ring order
     * @return the column, possibly outside the grid
     * @throws IndexOutOfBoundsException if the ring or the index is outside its range
     */
    int getRingColumn(int column, int row, int distance, int index);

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
    int getRingRow(int column, int row, int distance, int index);

    /**
     * Counts the rings around a cell that hold every cell whose centre lies within a world distance of the cell's centre: a search that walks
     * that many rings outward meets every cell within the distance.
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
    boolean overlaps(int column, int row, int left, int top, int right, int bottom);
}
