package org.fogofwarlabs.sc4j.engine.map.grid;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Computes the neighbours and rings of a lattice of cells addressed by column and row in which every cell has eight neighbours, the shared
 * index arithmetic of {@link SquareGridTopology} and {@link IsometricGridTopology}: the neighbours differ from the cell by at most one column
 * and one row, and ring {@code d} holds the cells whose column and row differ by at most {@code d}, one of them by exactly {@code d}.
 * <p>
 * The neighbours go clockwise in the index plane from the one with the same column and the row before. A ring lists its first row from the
 * lowest column to the highest, then its last row the same way, then for every row between them the cell of the lowest and the cell of the
 * highest column.
 */
final class LatticeUtils {
    /**
     * The number of neighbours of every cell.
     */
    static final int NEIGHBOUR_COUNT = 8;
    private static final int @NotNull [] NEIGHBOUR_COLUMNS = {0, 1, 1, 1, 0, -1, -1, -1};
    private static final int @NotNull [] NEIGHBOUR_ROWS = {-1, -1, 0, 1, 1, 1, 0, -1};

    /**
     * The number of cells of a ring per step of its distance.
     */
    private static final int RING_CELLS_PER_STEP = 8;
    /**
     * The number of edge rows of a ring, its first and its last.
     */
    private static final int EDGE_ROW_COUNT = 2;

    /**
     * Reads the column offset of a neighbour.
     *
     * @param neighbour the neighbour, {@code 0} up to {@link #NEIGHBOUR_COUNT} excluded
     * @return the offset of the neighbour's column
     * @throws IndexOutOfBoundsException if the neighbour is outside its range
     */
    static int getNeighbourColumnOffset(int neighbour) {
        return NEIGHBOUR_COLUMNS[requireNeighbour(neighbour)];
    }

    /**
     * Reads the row offset of a neighbour.
     *
     * @param neighbour the neighbour, {@code 0} up to {@link #NEIGHBOUR_COUNT} excluded
     * @return the offset of the neighbour's row
     * @throws IndexOutOfBoundsException if the neighbour is outside its range
     */
    static int getNeighbourRowOffset(int neighbour) {
        return NEIGHBOUR_ROWS[requireNeighbour(neighbour)];
    }

    /**
     * Counts the cells of a ring.
     *
     * @param distance the ring, {@code 0} for the centre cell
     * @return {@code 1} for the centre cell, {@code 8 * distance} otherwise
     * @throws IllegalArgumentException if the ring is negative
     */
    static int getRingCellCount(int distance) {
        if (distance < 0) {
            throw Exceptions.newIllegalArgumentException("A ring distance is negative: {0}", distance);
        }

        return distance == 0 ? 1 : RING_CELLS_PER_STEP * distance;
    }

    /**
     * Reads the column offset of a cell of a ring.
     *
     * @param distance the ring
     * @param index    the cell of the ring
     * @return the offset of the cell's column from the centre column
     * @throws IndexOutOfBoundsException if the ring or the index is outside its range
     */
    static int getRingColumnOffset(int distance, int index) {
        int edgeLength = requireRingIndex(distance, index);

        if (index < EDGE_ROW_COUNT * edgeLength) {
            return index % edgeLength - distance;
        }

        return (index - EDGE_ROW_COUNT * edgeLength) % EDGE_ROW_COUNT == 0 ? -distance : distance;
    }

    /**
     * Reads the row offset of a cell of a ring.
     *
     * @param distance the ring
     * @param index    the cell of the ring
     * @return the offset of the cell's row from the centre row
     * @throws IndexOutOfBoundsException if the ring or the index is outside its range
     */
    static int getRingRowOffset(int distance, int index) {
        int edgeLength = requireRingIndex(distance, index);

        if (index < edgeLength) {
            return -distance;
        }

        if (index < EDGE_ROW_COUNT * edgeLength) {
            return distance;
        }

        return 1 - distance + (index - EDGE_ROW_COUNT * edgeLength) / EDGE_ROW_COUNT;
    }

    private static int requireNeighbour(int neighbour) {
        if (neighbour < 0 || neighbour >= NEIGHBOUR_COUNT) {
            throw Exceptions.newIndexOutOfBoundsException("A cell has no neighbour {0}", neighbour);
        }

        return neighbour;
    }

    /**
     * Checks a cell of a ring and returns the number of cells of the ring's first row.
     */
    private static int requireRingIndex(int distance, int index) {
        if (distance < 0 || index < 0 || index >= getRingCellCount(distance)) {
            throw Exceptions.newIndexOutOfBoundsException("The ring {0} has no cell {1}", distance, index);
        }

        return EDGE_ROW_COUNT * distance + 1;
    }

    private LatticeUtils() {
    }
}
